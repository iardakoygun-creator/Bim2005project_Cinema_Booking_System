package com.cinema.repository;

import com.cinema.model.Movie;
import com.cinema.model.Seat;
import com.cinema.model.SeatStatus;
import com.cinema.model.Session;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * JDBC implementation of {@link Repository} for {@link Session} and its seat states using PreparedStatement only.
 */
public class JdbcSessionRepository implements Repository<Session, String> {
    private final DatabaseManager db;
    private final Repository<Movie, String> movieRepo;

    public JdbcSessionRepository(DatabaseManager db, Repository<Movie, String> movieRepo) {
        this.db = db;
        this.movieRepo = movieRepo;
    }

    private static String normalize(String id) {
        return id == null ? "" : id.trim().toUpperCase(Locale.ENGLISH);
    }

    @Override
    public Session save(Session session) {
        String upsertSession = """
                MERGE INTO sessions (session_id, movie_id, hall_name, date_time, row_count, col_count, ticket_price)
                KEY (session_id) VALUES (?, ?, ?, ?, ?, ?, ?)""";
        String upsertSeat = """
                MERGE INTO session_seats (session_id, seat_number, status)
                KEY (session_id, seat_number) VALUES (?, ?, ?)""";

        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(upsertSession)) {
                ps.setString(1, session.getSessionId());
                ps.setString(2, session.getMovie().movieId());
                ps.setString(3, session.getHallName());
                ps.setString(4, session.getDateTime());
                ps.setInt(5, session.getRows());
                ps.setInt(6, session.getCols());
                ps.setDouble(7, session.getTicketPrice());
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(upsertSeat)) {
                for (Seat seat : session.getSeats()) {
                    ps.setString(1, session.getSessionId());
                    ps.setString(2, seat.getSeatNumber());
                    ps.setString(3, seat.getStatus().name());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return null;
        });
        return session;
    }

    @Override
    public Optional<Session> findById(String id) {
        if (id == null || id.trim().isEmpty()) {
            return Optional.empty();
        }
        String sql = """
                SELECT session_id, movie_id, hall_name, date_time, row_count, col_count, ticket_price
                FROM sessions WHERE session_id = ?""";
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, normalize(id));
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return Optional.empty();
                    }
                    Optional<Movie> movieOpt = movieRepo.findById(rs.getString("movie_id"));
                    if (movieOpt.isEmpty()) {
                        return Optional.empty();
                    }
                    Session session = new Session(
                            rs.getString("session_id"),
                            movieOpt.get(),
                            rs.getString("hall_name"),
                            rs.getString("date_time"),
                            rs.getInt("row_count"),
                            rs.getInt("col_count"),
                            rs.getDouble("ticket_price")
                    );
                    loadSeatStatuses(conn, session);
                    return Optional.of(session);
                }
            }
        });
    }

    @Override
    public List<Session> findAll() {
        String sql = """
                SELECT session_id, movie_id, hall_name, date_time, row_count, col_count, ticket_price
                FROM sessions ORDER BY session_id""";
        return db.withConnection(conn -> {
            List<Session> results = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Optional<Movie> movieOpt = movieRepo.findById(rs.getString("movie_id"));
                    if (movieOpt.isPresent()) {
                        Session session = new Session(
                                rs.getString("session_id"),
                                movieOpt.get(),
                                rs.getString("hall_name"),
                                rs.getString("date_time"),
                                rs.getInt("row_count"),
                                rs.getInt("col_count"),
                                rs.getDouble("ticket_price")
                        );
                        loadSeatStatuses(conn, session);
                        results.add(session);
                    }
                }
            }
            return results;
        });
    }

    private void loadSeatStatuses(java.sql.Connection conn, Session session) throws java.sql.SQLException {
        String seatSql = "SELECT seat_number, status FROM session_seats WHERE session_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(seatSql)) {
            ps.setString(1, session.getSessionId());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String seatNumber = rs.getString("seat_number");
                    SeatStatus status = SeatStatus.valueOf(rs.getString("status"));
                    session.findSeat(seatNumber).ifPresent(seat -> seat.restoreStatus(status));
                }
            }
        }
    }

    @Override
    public boolean deleteById(String id) {
        if (id == null || id.trim().isEmpty()) {
            return false;
        }
        String sql = "DELETE FROM sessions WHERE session_id = ?";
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
        String sql = "SELECT COUNT(*) FROM sessions";
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        });
    }

    @Override
    public void clear() {
        String sql = "DELETE FROM sessions";
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.executeUpdate();
            }
            return null;
        });
    }
}
