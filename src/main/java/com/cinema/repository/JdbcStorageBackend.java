package com.cinema.repository;

import com.cinema.model.Booking;
import com.cinema.model.Movie;
import com.cinema.model.Session;
import com.cinema.model.WaitlistEntry;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.util.Deque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Embedded H2 JDBC storage backend using the exact same {@link Repository} interface as CSV storage.
 */
public class JdbcStorageBackend implements StorageBackend {
    private final DatabaseManager db;
    private final Repository<Movie, String> movieRepo;
    private final Repository<Session, String> sessionRepo;
    private final Repository<Booking, String> bookingRepo;

    public JdbcStorageBackend(Path dataDir) {
        this.db = new DatabaseManager(dataDir);
        this.movieRepo = new JdbcMovieRepository(db);
        this.sessionRepo = new JdbcSessionRepository(db, movieRepo);
        this.bookingRepo = new JdbcBookingRepository(db, sessionRepo);
    }

    @Override
    public Repository<Movie, String> movieRepository() {
        return movieRepo;
    }

    @Override
    public Repository<Session, String> sessionRepository() {
        return sessionRepo;
    }

    @Override
    public Repository<Booking, String> bookingRepository() {
        return bookingRepo;
    }

    @Override
    public String modeName() {
        return "db (H2 JDBC: " + db.getJdbcUrl() + ")";
    }

    @Override
    public boolean hasExistingData() {
        return movieRepo.count() > 0 || sessionRepo.count() > 0 || bookingRepo.count() > 0;
    }

    @Override
    public void load(AtomicInteger bookingCounter, AtomicInteger waitlistCounter, Deque<WaitlistEntry> waitlist) {
        String counterSql = "SELECT counter_key, counter_value FROM counters";
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(counterSql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String key = rs.getString("counter_key");
                    int val = rs.getInt("counter_value");
                    if ("bookingCounter".equals(key)) {
                        bookingCounter.set(val);
                    } else if ("waitlistCounter".equals(key)) {
                        waitlistCounter.set(val);
                    }
                }
            }
            return null;
        });

        waitlist.clear();
        String waitlistSql = "SELECT entry_id, session_id, customer_name, seat_count, requested_at FROM waitlist ORDER BY entry_id";
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(waitlistSql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    waitlist.addLast(new WaitlistEntry(
                            rs.getString("entry_id"),
                            rs.getString("session_id"),
                            rs.getString("customer_name"),
                            rs.getInt("seat_count"),
                            LocalDateTime.parse(rs.getString("requested_at"))
                    ));
                }
            }
            return null;
        });
    }

    @Override
    public void save(int bookingCounter, int waitlistCounter, Deque<WaitlistEntry> waitlist) {
        runInTransaction(() -> {
            saveCounters(bookingCounter, waitlistCounter);
            saveWaitlist(waitlist);
            return null;
        });
    }

    @Override
    public void saveCounters(int bookingCounter, int waitlistCounter) {
        String sql = "MERGE INTO counters (counter_key, counter_value) KEY (counter_key) VALUES (?, ?)";
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, "bookingCounter");
                ps.setInt(2, bookingCounter);
                ps.executeUpdate();

                ps.setString(1, "waitlistCounter");
                ps.setInt(2, waitlistCounter);
                ps.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public void saveWaitlist(Deque<WaitlistEntry> waitlist) {
        String clearSql = "DELETE FROM waitlist";
        String insertSql = """
                INSERT INTO waitlist (entry_id, session_id, customer_name, seat_count, requested_at)
                VALUES (?, ?, ?, ?, ?)""";
        db.withConnection(conn -> {
            try (PreparedStatement clearPs = conn.prepareStatement(clearSql)) {
                clearPs.executeUpdate();
            }
            try (PreparedStatement insertPs = conn.prepareStatement(insertSql)) {
                for (WaitlistEntry entry : waitlist) {
                    insertPs.setString(1, entry.entryId());
                    insertPs.setString(2, entry.sessionId());
                    insertPs.setString(3, entry.customerName());
                    insertPs.setInt(4, entry.seatCount());
                    insertPs.setString(5, entry.requestedAt().toString());
                    insertPs.addBatch();
                }
                insertPs.executeBatch();
            }
            return null;
        });
    }

    @Override
    public <R> R runInTransaction(Supplier<R> action) {
        return db.runInTransaction(action);
    }
}
