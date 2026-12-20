package com.cinema.repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.function.Supplier;

/**
 * Manages the embedded H2 JDBC database, schema creation, and per-thread transactions.
 * All SQL statements across the application use PreparedStatement parameters only.
 */
public class DatabaseManager {
    private final String jdbcUrl;
    private final Path dbPath;
    private final ThreadLocal<Connection> activeTx = new ThreadLocal<>();

    public DatabaseManager(Path dataDir) {
        try {
            Files.createDirectories(dataDir);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot create database directory: " + dataDir, e);
        }
        this.dbPath = dataDir.toAbsolutePath().normalize().resolve("cinema");
        this.jdbcUrl = "jdbc:h2:file:" + this.dbPath;
        initSchema();
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }

    public Path getDbFilePath() {
        return Path.of(dbPath.toString() + ".mv.db");
    }

    public Connection openConnection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, "sa", "");
    }

    public boolean isInTransaction() {
        return activeTx.get() != null;
    }

    public <R> R withConnection(SqlFunction<Connection, R> action) {
        Connection txConn = activeTx.get();
        if (txConn != null) {
            try {
                return action.apply(txConn);
            } catch (SQLException e) {
                throw new IllegalStateException("Database error: " + e.getMessage(), e);
            }
        }
        try (Connection conn = openConnection()) {
            return action.apply(conn);
        } catch (SQLException e) {
            throw new IllegalStateException("Database error: " + e.getMessage(), e);
        }
    }

    public <R> R runInTransaction(Supplier<R> action) {
        if (activeTx.get() != null) {
            return action.get();
        }
        try (Connection conn = openConnection()) {
            conn.setAutoCommit(false);
            activeTx.set(conn);
            try {
                R result = action.get();
                conn.commit();
                return result;
            } catch (RuntimeException e) {
                try {
                    conn.rollback();
                } catch (SQLException rollbackEx) {
                    e.addSuppressed(rollbackEx);
                }
                throw e;
            } finally {
                activeTx.remove();
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Transaction failed: " + e.getMessage(), e);
        }
    }

    private void initSchema() {
        String createMovies = """
                CREATE TABLE IF NOT EXISTS movies (
                    movie_id VARCHAR(64) PRIMARY KEY,
                    title VARCHAR(255) NOT NULL,
                    genre VARCHAR(128) NOT NULL,
                    duration_minutes INT NOT NULL
                )""";
        String createSessions = """
                CREATE TABLE IF NOT EXISTS sessions (
                    session_id VARCHAR(64) PRIMARY KEY,
                    movie_id VARCHAR(64) NOT NULL,
                    hall_name VARCHAR(128) NOT NULL,
                    date_time VARCHAR(32) NOT NULL,
                    row_count INT NOT NULL,
                    col_count INT NOT NULL,
                    ticket_price DOUBLE NOT NULL,
                    FOREIGN KEY (movie_id) REFERENCES movies(movie_id)
                )""";
        String createSeats = """
                CREATE TABLE IF NOT EXISTS session_seats (
                    session_id VARCHAR(64) NOT NULL,
                    seat_number VARCHAR(16) NOT NULL,
                    status VARCHAR(16) NOT NULL,
                    PRIMARY KEY (session_id, seat_number),
                    FOREIGN KEY (session_id) REFERENCES sessions(session_id) ON DELETE CASCADE
                )""";
        String createBookings = """
                CREATE TABLE IF NOT EXISTS bookings (
                    booking_id VARCHAR(64) PRIMARY KEY,
                    customer_name VARCHAR(255) NOT NULL,
                    session_id VARCHAR(64) NOT NULL,
                    active BOOLEAN NOT NULL,
                    total_price DOUBLE NOT NULL,
                    created_at VARCHAR(64) NOT NULL,
                    seat_codes VARCHAR(1024) NOT NULL,
                    FOREIGN KEY (session_id) REFERENCES sessions(session_id) ON DELETE CASCADE
                )""";
        String createWaitlist = """
                CREATE TABLE IF NOT EXISTS waitlist (
                    entry_id VARCHAR(64) PRIMARY KEY,
                    session_id VARCHAR(64) NOT NULL,
                    customer_name VARCHAR(255) NOT NULL,
                    seat_count INT NOT NULL,
                    requested_at VARCHAR(64) NOT NULL
                )""";
        String createCounters = """
                CREATE TABLE IF NOT EXISTS counters (
                    counter_key VARCHAR(64) PRIMARY KEY,
                    counter_value INT NOT NULL
                )""";

        withConnection(conn -> {
            for (String ddl : new String[]{createMovies, createSessions, createSeats, createBookings, createWaitlist, createCounters}) {
                try (PreparedStatement ps = conn.prepareStatement(ddl)) {
                    ps.executeUpdate();
                }
            }
            return null;
        });
    }

    @FunctionalInterface
    public interface SqlFunction<T, R> {
        R apply(T input) throws SQLException;
    }
}
