package com.cinema.cli;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Startup configuration parsed from command-line flags and environment variables.
 */
public record AppConfig(
        boolean showHelp,
        boolean showVersion,
        Path dataDir,
        String storageMode,
        long autoSaveSeconds,
        double defaultTicketPrice,
        List<String> commandArgs
) {
    public static final String VERSION = "1.0.0";
    public static final String ENV_AUTOSAVE_SECONDS = "CINEMA_AUTOSAVE_SECONDS";
    public static final String ENV_TICKET_PRICE = "CINEMA_TICKET_PRICE";
    public static final long DEFAULT_AUTOSAVE_SECONDS = 60L;
    public static final double DEFAULT_TICKET_PRICE = 150.00;

    public static AppConfig parse(String[] args) {
        boolean help = false;
        boolean version = false;
        Path dataDir = Path.of("data");
        String storage = "file";
        List<String> commandArgs = new ArrayList<>();

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (!commandArgs.isEmpty()) {
                commandArgs.add(arg);
                continue;
            }
            switch (arg) {
                case "--help", "-h" -> help = true;
                case "--version", "-v" -> version = true;
                case "--data-dir" -> {
                    if (i + 1 >= args.length || args[i + 1].trim().isEmpty()) {
                        throw new IllegalArgumentException("Option --data-dir requires a directory path.");
                    }
                    dataDir = Path.of(args[++i].trim());
                }
                case "--storage" -> {
                    if (i + 1 >= args.length || args[i + 1].trim().isEmpty()) {
                        throw new IllegalArgumentException("Option --storage requires 'file' or 'db'.");
                    }
                    storage = args[++i].trim().toLowerCase(Locale.ENGLISH);
                    if (!"file".equals(storage) && !"db".equals(storage)) {
                        throw new IllegalArgumentException("Invalid --storage value '" + storage + "'. Expected 'file' or 'db'.");
                    }
                }
                default -> {
                    if (arg.startsWith("-")) {
                        throw new IllegalArgumentException("Unknown option: " + arg);
                    }
                    commandArgs.add(arg);
                }
            }
        }

        long autoSaveSeconds = parsePositiveLongEnv(ENV_AUTOSAVE_SECONDS, DEFAULT_AUTOSAVE_SECONDS);
        double defaultPrice = parseNonNegativeDoubleEnv(ENV_TICKET_PRICE, DEFAULT_TICKET_PRICE);

        return new AppConfig(help, version, dataDir, storage, autoSaveSeconds, defaultPrice, List.copyOf(commandArgs));
    }

    private static long parsePositiveLongEnv(String name, long defaultValue) {
        String raw = System.getenv(name);
        if (raw == null || raw.trim().isEmpty()) {
            return defaultValue;
        }
        try {
            long value = Long.parseLong(raw.trim());
            if (value <= 0) {
                System.err.println("Warning: " + name + " must be positive; using default " + defaultValue + ".");
                return defaultValue;
            }
            return value;
        } catch (NumberFormatException e) {
            System.err.println("Warning: Invalid integer in " + name + "='" + raw + "'; using default " + defaultValue + ".");
            return defaultValue;
        }
    }

    private static double parseNonNegativeDoubleEnv(String name, double defaultValue) {
        String raw = System.getenv(name);
        if (raw == null || raw.trim().isEmpty()) {
            return defaultValue;
        }
        try {
            double value = Double.parseDouble(raw.trim());
            if (Double.isNaN(value) || value < 0) {
                System.err.println("Warning: " + name + " must be non-negative; using default " + defaultValue + ".");
                return defaultValue;
            }
            return value;
        } catch (NumberFormatException e) {
            System.err.println("Warning: Invalid number in " + name + "='" + raw + "'; using default " + defaultValue + ".");
            return defaultValue;
        }
    }
}
