package com.cinema.repository;

import com.cinema.model.Booking;
import com.cinema.model.Seat;
import com.cinema.model.Session;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * JDBC implementation of {@link Repository} for {@link Booking} using PreparedStatement only.
 */
public class JdbcBookingRepository implements Repository<Booking, String> {
    private final DatabaseManager db;
    private final Repository<Session, String> sessionRepo;

    public JdbcBookingRepository(DatabaseManager db, Repository<Session, String> sessionRepo) {
        this.db = db;
        this.sessionRepo = sessionRepo;
    }

    private static String normalize(String id) {
        return id == null ? "" : id.trim().toUpperCase(Locale.ENGLISH);
    }

    @Override
    public Booking save(Booking booking) {
        String sql = """
                MERGE INTO bookings (booking_id, customer_name, session_id, active, total_price, created_at, seat_codes)
                KEY (booking_id) VALUES (?, ?, ?, ?, ?, ?, ?)""";
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, booking.getBookingId());
                ps.setString(2, booking.getCustomerName());
                ps.setString(3, booking.getSession().getSessionId());
                ps.setBoolean(4, booking.isActive());
                ps.setDouble(5, booking.getTotalPrice());
                ps.setString(6, booking.getCreatedAt().toString());
                ps.setString(7, String.join(";", booking.getSeatNumbers()));
                ps.executeUpdate();
            }
            return null;
        });
        return booking;
    }

    @Override
    public Optional<Booking> findById(String id) {
        if (id == null || id.trim().isEmpty()) {
            return Optional.empty();
        }
        String sql = """
                SELECT booking_id, customer_name, session_id, active, total_price, created_at, seat_codes
                FROM bookings WHERE booking_id = ?""";
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, normalize(id));
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return Optional.empty();
                    }
                    return mapRow(rs);
                }
            }
        });
    }

    @Override
    public List<Booking> findAll() {
        String sql = """
                SELECT booking_id, customer_name, session_id, active, total_price, created_at, seat_codes
                FROM bookings ORDER BY booking_id""";
        return db.withConnection(conn -> {
            List<Booking> results = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    mapRow(rs).ifPresent(results::add);
                }
            }
            return results;
        });
    }

    private Optional<Booking> mapRow(ResultSet rs) throws java.sql.SQLException {
        Optional<Session> sessionOpt = sessionRepo.findById(rs.getString("session_id"));
        if (sessionOpt.isEmpty()) {
            return Optional.empty();
        }
        Session session = sessionOpt.get();
        List<Seat> seats = Arrays.stream(rs.getString("seat_codes").split(";"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(session::findSeat)
                .flatMap(Optional::stream)
                .toList();
        if (seats.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Booking(
                rs.getString("booking_id"),
                rs.getString("customer_name"),
                session,
                seats,
                rs.getDouble("total_price"),
                LocalDateTime.parse(rs.getString("created_at")),
                rs.getBoolean("active")
        ));
    }

    @Override
    public boolean deleteById(String id) {
        if (id == null || id.trim().isEmpty()) {
            return false;
        }
        String sql = "DELETE FROM bookings WHERE booking_id = ?";
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, normalize(id));
                return ps.executeUpdate() > 0;
            }
        });
    }

    @Override
    public boolean existsById(String id) {
        return findById(id).isPresent();
    }

    @Override
    public long count() {
        String sql = "SELECT COUNT(*) FROM bookings";
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        });
    }

    @Override
    public void clear() {
        String sql = "DELETE FROM bookings";
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.executeUpdate();
            }
            return null;
        });
    }
}
