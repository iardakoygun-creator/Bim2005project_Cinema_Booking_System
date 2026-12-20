package com.cinema;

import com.cinema.cli.AppConfig;
import com.cinema.cli.CinemaCommands;
import com.cinema.cli.CommandRegistry;
import com.cinema.cli.CommandTokenizer;
import com.cinema.model.Movie;
import com.cinema.repository.FileStorageBackend;
import com.cinema.service.AutoSaveService;
import com.cinema.service.CinemaManager;
import com.cinema.service.ReportService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CliReportsAndAnnotationsTest {
    @TempDir
    Path tempDir;

    @Test
    void annotationsValidateMovieFieldsAtRuntime() {
        assertThrows(IllegalArgumentException.class, () -> new Movie("", "Title", "Sci-Fi", 120));
        assertThrows(IllegalArgumentException.class, () -> new Movie("M9", "   ", "Sci-Fi", 120));
        assertThrows(IllegalArgumentException.class, () -> new Movie("M9", "Title", "Sci-Fi", 0));
        assertThrows(IllegalArgumentException.class, () -> new Movie("M9", "Title", "Sci-Fi", 999));
    }

    @Test
    void commandRegistryDiscoversAndDispatchesAnnotatedCommands() {
        CinemaManager manager = new CinemaManager(new FileStorageBackend(tempDir.resolve("cli")), 150.00);
        manager.initializeSampleData();
        ReportService reports = new ReportService(manager);
        CommandRegistry registry = new CommandRegistry();
        CinemaCommands commands = new CinemaCommands(manager, reports, registry);
        registry.register(commands);

        assertTrue(registry.listCommands().size() >= 20);
        assertTrue(registry.dispatch(CommandTokenizer.tokenize(
                "movie add --id M9 --title \"Arrival\" --genre \"Sci-Fi\" --duration 116")));
        assertTrue(manager.findMovieById("M9").isPresent());

        assertFalse(registry.dispatch(CommandTokenizer.tokenize("unknown command")));
        assertFalse(registry.dispatch(CommandTokenizer.tokenize("movie add --id M10")));
        assertThrows(IllegalArgumentException.class, () -> CommandTokenizer.tokenize("movie add --title \"unclosed"));
    }

    @Test
    void appConfigParsesValidFlagsAndRejectsBadUsage() {
        AppConfig help = AppConfig.parse(new String[]{"--help"});
        assertTrue(help.showHelp());

        AppConfig cfg = AppConfig.parse(new String[]{"--data-dir", "./custom", "--storage", "db"});
        assertEquals(Path.of("./custom"), cfg.dataDir());
        assertEquals("db", cfg.storageMode());
        assertEquals(AppConfig.DEFAULT_AUTOSAVE_SECONDS, cfg.autoSaveSeconds());

        assertThrows(IllegalArgumentException.class, () -> AppConfig.parse(new String[]{"--storage", "oracle"}));
        assertThrows(IllegalArgumentException.class, () -> AppConfig.parse(new String[]{"--bogus"}));
        assertThrows(IllegalArgumentException.class, () -> AppConfig.parse(new String[]{"--data-dir"}));
    }

    @Test
    void streamReportsRankAndAggregateAccurately() {
        CinemaManager manager = new CinemaManager(new FileStorageBackend(tempDir.resolve("reports")), 100.00);
        manager.initializeSampleData();
        manager.reserveSeats("Alice", "S3", List.of("A1", "A2", "A3"));
        ReportService reports = new ReportService(manager);

        List<ReportService.OccupancyRow> occ = reports.occupancyReport();
        assertEquals("S3", occ.get(0).sessionId());
        assertEquals(25.0, occ.get(0).occupancyPercent(), 0.01);

        List<ReportService.PopularMovieRow> popular = reports.popularMoviesReport();
        assertEquals("M2", popular.get(0).movieId());
        assertEquals(3, popular.get(0).seatsSold());
        assertEquals(300.00, popular.get(0).revenue(), 0.01);

        List<ReportService.RevenueRow> revenue = reports.revenueByHallReport();
        assertEquals("Hall 1", revenue.get(0).hallName());
        assertEquals(400.00, revenue.get(0).totalRevenue(), 0.01);

        List<ReportService.CustomerActivityRow> customers = reports.customerActivityReport();
        assertEquals("Alice", customers.get(0).customerName());
        assertEquals(3, customers.get(0).activeSeats());
    }

    @Test
    void autoSavePersistsDirtyDataAndShutsDownCleanly() throws Exception {
        Path saveDir = tempDir.resolve("autosave");
        CinemaManager manager = new CinemaManager(new FileStorageBackend(saveDir), 150.00);
        manager.initializeSampleData();

        try (AutoSaveService autoSave = new AutoSaveService(manager, 1)) {
            autoSave.start();
            assertTrue(autoSave.isRunning());
            Thread.sleep(1500);
            assertTrue(Files.exists(saveDir.resolve("movies.csv")));
        }
    }
}
