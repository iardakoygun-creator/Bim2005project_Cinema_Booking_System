package com.cinema;

import com.cinema.model.Booking;
import com.cinema.model.SeatStatus;
import com.cinema.model.Session;
import com.cinema.repository.FileStorageBackend;
import com.cinema.repository.JdbcStorageBackend;
import com.cinema.service.CinemaManager;
import com.cinema.service.ReportService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PersistenceAndDatabaseTest {
    @TempDir
    Path tempDir;

    @Test
    void csvPersistenceRoundTripsStateCountersAndEscapedText() throws IOException {
        Path csvDir = tempDir.resolve("csv");
        CinemaManager writer = new CinemaManager(new FileStorageBackend(csvDir), 150.00);
        writer.initializeSampleData();
        writer.addMovie("M4", "Hello, \"World\"", "Drama, Sci-Fi", 120);

        Booking bk102 = writer.reserveSeats("Test, User 1", "S2", List.of("A1"));
        writer.cancelBooking(bk102.getBookingId());
        writer.reserveSeats("Test User 2", "S2", List.of("A1"));
        writer.updateSeatAvailability("S2", "A2", true);
        writer.addToWaitlist("S2", "Waiting Guest", 2);
        writer.saveNow();

        CinemaManager reader = new CinemaManager(new FileStorageBackend(csvDir), 150.00);
        reader.loadData();

        assertEquals("Hello, \"World\"", reader.findMovieById("M4").orElseThrow().title());
        assertFalse(reader.findBookingById("BK-102").orElseThrow().isActive());
        assertTrue(reader.findBookingById("BK-103").orElseThrow().isActive());
        assertEquals("Test, User 1", reader.findBookingById("BK-102").orElseThrow().getCustomerName());

        Session s2 = reader.findSessionById("S2").orElseThrow();
        assertEquals(SeatStatus.RESERVED, s2.findSeat("A1").orElseThrow().getStatus());
        assertEquals(SeatStatus.BLOCKED, s2.findSeat("A2").orElseThrow().getStatus());
        assertEquals(1, reader.getWaitlist().size());

        Booking next = reader.reserveSeats("Test User 3", "S2", List.of("A3"));
        assertEquals("BK-104", next.getBookingId());
    }

    @Test
    void h2DatabasePersistenceAndAtomicRollbackWork() throws IOException {
        Path dbDir = tempDir.resolve("h2db");
        try (JdbcStorageBackend backend = new JdbcStorageBackend(dbDir)) {
            CinemaManager manager = new CinemaManager(backend, 200.00);
            manager.loadOrInitializeSampleData();

            Booking bk = manager.reserveSeats("Deniz", "S2", List.of("A1", "A2"));
            assertEquals("BK-102", bk.getBookingId());

            // Conflicting booking must roll back cleanly without affecting A3.
            assertThrows(IllegalStateException.class,
                    () -> manager.reserveSeats("Fail User", "S2", List.of("A3", "A1")));

            Session s2 = manager.findSessionById("S2").orElseThrow();
            assertEquals(SeatStatus.AVAILABLE, s2.findSeat("A3").orElseThrow().getStatus());
            assertEquals(SeatStatus.RESERVED, s2.findSeat("A1").orElseThrow().getStatus());
            assertTrue(manager.cancelBooking("BK-102"));
            assertEquals(SeatStatus.AVAILABLE,
                    manager.findSessionById("S2").orElseThrow().findSeat("A1").orElseThrow().getStatus());
        }

        // Reopen DB from disk and verify data survived restart.
        try (JdbcStorageBackend reopened = new JdbcStorageBackend(dbDir)) {
            CinemaManager reloaded = new CinemaManager(reopened, 200.00);
            reloaded.loadOrInitializeSampleData();
            assertEquals(3, reloaded.getAllMovies().size());
            assertEquals(4, reloaded.getAllSessions().size());
            assertFalse(reloaded.findBookingById("BK-102").orElseThrow().isActive());
            assertEquals(SeatStatus.AVAILABLE,
                    reloaded.findSessionById("S2").orElseThrow().findSeat("A1").orElseThrow().getStatus());
        }
    }

    @Test
    void reportCsvExportWritesValidFile() throws IOException {
        CinemaManager manager = new CinemaManager(new FileStorageBackend(tempDir.resolve("export")), 150.00);
        manager.initializeSampleData();
        ReportService reports = new ReportService(manager);

        Path outFile = tempDir.resolve("occupancy_report.csv");
        reports.exportReportCsv("occupancy", outFile);
        assertTrue(Files.exists(outFile));

        List<String> lines = Files.readAllLines(outFile);
        assertTrue(lines.size() >= 5);
        assertTrue(lines.get(0).startsWith("sessionId,movieTitle,hallName"));
        assertThrows(IllegalArgumentException.class, () -> reports.exportReportCsv("invalid-name", outFile));
    }
}
