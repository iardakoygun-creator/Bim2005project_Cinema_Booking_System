package com.cinema.repository;

import com.cinema.model.Movie;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * JDBC implementation of {@link Repository} for {@link Movie} using PreparedStatement only.
 */
public class JdbcMovieRepository implements Repository<Movie, String> {
    private final DatabaseManager db;

    public JdbcMovieRepository(DatabaseManager db) {
        this.db = db;
    }

    private static String normalize(String id) {
        return id == null ? "" : id.trim().toUpperCase(Locale.ENGLISH);
    }

    @Override
    public Movie save(Movie movie) {
        String sql = "MERGE INTO movies (movie_id, title, genre, duration_minutes) KEY (movie_id) VALUES (?, ?, ?, ?)";
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, movie.movieId());
                ps.setString(2, movie.title());
                ps.setString(3, movie.genre());
                ps.setInt(4, movie.durationMinutes());
                ps.executeUpdate();
            }
            return null;
        });
        return movie;
    }

    @Override
    public Optional<Movie> findById(String id) {
        if (id == null || id.trim().isEmpty()) {
            return Optional.empty();
        }
        String sql = "SELECT movie_id, title, genre, duration_minutes FROM movies WHERE movie_id = ?";
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, normalize(id));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return Optional.of(new Movie(
                                rs.getString("movie_id"),
                                rs.getString("title"),
                                rs.getString("genre"),
                                rs.getInt("duration_minutes")
                        ));
                    }
                    return Optional.empty();
                }
            }
        });
    }

    @Override
    public List<Movie> findAll() {
        String sql = "SELECT movie_id, title, genre, duration_minutes FROM movies ORDER BY movie_id";
        return db.withConnection(conn -> {
            List<Movie> results = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(new Movie(
                            rs.getString("movie_id"),
                            rs.getString("title"),
                            rs.getString("genre"),
                            rs.getInt("duration_minutes")
                    ));
                }
            }
            return results;
        });
    }

    @Override
    public boolean deleteById(String id) {
        if (id == null || id.trim().isEmpty()) {
            return false;
        }
        String sql = "DELETE FROM movies WHERE movie_id = ?";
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
        String sql = "SELECT COUNT(*) FROM movies";
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        });
    }

    @Override
    public void clear() {
        String sql = "DELETE FROM movies";
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.executeUpdate();
            }
            return null;
        });
    }
}
