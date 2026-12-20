package com.cinema.cli;

import com.cinema.repository.FileStorageBackend;
import com.cinema.repository.JdbcStorageBackend;
import com.cinema.repository.StorageBackend;
import com.cinema.service.AutoSaveService;
import com.cinema.service.CinemaManager;
import com.cinema.service.ReportService;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Main entry point for the Cinema Ticket Booking System CLI.
 * Supports --help, --version, --data-dir, --storage (file|db), one-shot commands, and interactive REPL mode.
 */
public class CinemaApp {
    public static void main(String[] args) {
        int exitCode = run(args);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    static int run(String[] args) {
        AppConfig config;
        try {
            config = AppConfig.parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println("Usage error: " + e.getMessage());
            System.err.println("Run with --help for usage instructions.");
            return 2;
        }

        if (config.showHelp()) {
            printHelp();
            return 0;
        }
        if (config.showVersion()) {
            System.out.println("Cinema Ticket Booking System v" + AppConfig.VERSION);
            return 0;
        }

        StorageBackend storage = "db".equals(config.storageMode())
                ? new JdbcStorageBackend(config.dataDir())
                : new FileStorageBackend(config.dataDir());

        CinemaManager manager = new CinemaManager(storage, config.defaultTicketPrice());
        try {
            manager.loadOrInitializeSampleData();
        } catch (IOException | RuntimeException e) {
            System.err.println("Error loading data: " + e.getMessage());
            storage.close();
            return 1;
        }

        ReportService reports = new ReportService(manager);
        CommandRegistry registry = new CommandRegistry();
        CinemaCommands commands = new CinemaCommands(manager, reports, registry);
        registry.register(commands);

        // One-shot command mode (e.g., java -jar target/cinema-booking-system.jar --data-dir ./data movie list)
        if (!config.commandArgs().isEmpty()) {
            boolean ok = registry.dispatch(config.commandArgs());
            storage.close();
            return ok ? 0 : 1;
        }

        // Interactive REPL mode with background ScheduledExecutorService auto-save
        try (AutoSaveService autoSave = new AutoSaveService(manager, config.autoSaveSeconds())) {
            Thread shutdownHook = new Thread(() -> {
                autoSave.close();
                storage.close();
            }, "cinema-shutdown-hook");
            Runtime.getRuntime().addShutdownHook(shutdownHook);

            autoSave.start();
            System.out.println("Cinema Ticket Booking System v" + AppConfig.VERSION);
            System.out.println("Storage   : " + storage.modeName());
            System.out.println("Auto-save : every " + autoSave.getIntervalSeconds()
                    + "s (env: " + AppConfig.ENV_AUTOSAVE_SECONDS + ")");
            System.out.println("Type 'help' to list commands, or 'exit' to quit.");

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
                while (!commands.isExitRequested()) {
                    System.out.print("cinema> ");
                    System.out.flush();
                    String line = reader.readLine();
                    if (line == null) {
                        break;
                    }
                    String trimmed = line.trim();
                    if (trimmed.isEmpty()) {
                        continue;
                    }
                    try {
                        List<String> tokens = CommandTokenizer.tokenize(trimmed);
                        registry.dispatch(tokens);
                    } catch (IllegalArgumentException e) {
                        System.err.println("Error: " + e.getMessage());
                    }
                }
            } catch (IOException e) {
                System.err.println("Input error: " + e.getMessage());
            } finally {
                try {
                    Runtime.getRuntime().removeShutdownHook(shutdownHook);
                } catch (IllegalStateException ignored) {
                    // JVM is already shutting down.
                }
                autoSave.close();
                try {
                    manager.saveNow();
                } catch (IOException e) {
                    System.err.println("Error saving data on exit: " + e.getMessage());
                }
                storage.close();
            }
            System.out.println("Data saved. Goodbye!");
            return 0;
        }
    }

    private static void printHelp() {
        System.out.println(String.format(Locale.ENGLISH, """
                Cinema Ticket Booking System v%s

                Usage:
                  java -jar target/cinema-booking-system.jar [options] [command ...]

                Options:
                  --help, -h             Show this help message and exit (code 0)
                  --version, -v          Show version information and exit (code 0)
                  --data-dir <path>      Directory for CSV files or H2 database (default: ./data)
                  --storage <file|db>    Storage backend: 'file' (CSV) or 'db' (embedded H2 JDBC) (default: file)

                Environment variables:
                  %s   Auto-save interval in seconds (default: %d)
                  %s        Default ticket price for new sessions (default: %.2f)

                When run without a command, starts the interactive 'cinema>' terminal.
                Type 'help' inside the terminal to list all available commands.""",
                AppConfig.VERSION,
                AppConfig.ENV_AUTOSAVE_SECONDS,
                AppConfig.DEFAULT_AUTOSAVE_SECONDS,
                AppConfig.ENV_TICKET_PRICE,
                AppConfig.DEFAULT_TICKET_PRICE
        ));
    }
}
