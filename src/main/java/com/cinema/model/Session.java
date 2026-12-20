package com.cinema.model;

import com.cinema.annotation.NotBlank;
import com.cinema.annotation.Range;
import com.cinema.annotation.Validator;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Represents a scheduled screening of a {@link Movie} with an ordered seat grid.
 * Uses a {@link LinkedHashMap} to provide O(1) lookup by seat code while preserving row-major display order.
 */
public class Session {
    @NotBlank(message = "Session ID cannot be empty.")
    private final String sessionId;

    private Movie movie;

    @NotBlank(message = "Hall name cannot be empty.")
    private String hallName;

    @NotBlank(message = "Date/time cannot be empty.")
    private String dateTime;

    @Range(min = 1, max = 26, message = "Number of rows must be between 1 and 26.")
    private final int rows;

    @Range(min = 1, max = 26, message = "Number of columns must be between 1 and 26.")
    private final int cols;

    @Range(min = 0, max = 100000, message = "Ticket price must be non-negative.")
    private double ticketPrice;

    private final Map<String, Seat> seats;

    public Session(String sessionId, Movie movie, String hallName, String dateTime, int rows, int cols, double ticketPrice) {
        this.sessionId = sessionId == null ? null : sessionId.trim().toUpperCase(Locale.ENGLISH);
        this.movie = Objects.requireNonNull(movie, "Movie cannot be null.");
        this.hallName = hallName == null ? null : hallName.trim();
        this.dateTime = dateTime == null ? null : dateTime.trim();
        this.rows = rows;
        this.cols = cols;
        this.ticketPrice = ticketPrice;
        Validator.validate(this);

        if (this.sessionId.contains("|") || this.sessionId.contains("\n") || this.sessionId.contains("\r")) {
            throw new IllegalArgumentException("Session ID cannot contain '|' or line breaks.");
        }

        this.seats = new LinkedHashMap<>(rows * cols);
        for (int r = 0; r < rows; r++) {
            char rowLetter = (char) ('A' + r);
            for (int c = 1; c <= cols; c++) {
                String code = "" + rowLetter + c;
                this.seats.put(code, new Seat(code));
            }
        }
    }

    public String getSessionId() {
        return sessionId;
    }

    public Movie getMovie() {
        return movie;
    }

    public void setMovie(Movie movie) {
        this.movie = Objects.requireNonNull(movie, "Movie cannot be null.");
    }

    public String getHallName() {
        return hallName;
    }

    public void setHallName(String hallName) {
        if (hallName == null || hallName.trim().isEmpty()) {
            throw new IllegalArgumentException("Hall name cannot be empty.");
        }
        this.hallName = hallName.trim();
    }

    public String getDateTime() {
        return dateTime;
    }

    public void setDateTime(String dateTime) {
        if (dateTime == null || dateTime.trim().isEmpty()) {
            throw new IllegalArgumentException("Date/time cannot be empty.");
        }
        this.dateTime = dateTime.trim();
    }

    public int getRows() {
        return rows;
    }

    public int getCols() {
        return cols;
    }

    public double getTicketPrice() {
        return ticketPrice;
    }

    public void setTicketPrice(double ticketPrice) {
        if (Double.isNaN(ticketPrice) || ticketPrice < 0) {
            throw new IllegalArgumentException("Ticket price must be non-negative.");
        }
        this.ticketPrice = ticketPrice;
    }

    public List<Seat> getSeats() {
        return new ArrayList<>(seats.values());
    }

    public List<Seat> getAvailableSeats() {
        return seats.values().stream()
                .filter(Seat::isAvailable)
                .toList();
    }

    public int getTotalSeatCount() {
        return seats.size();
    }

    public long countByStatus(SeatStatus status) {
        return seats.values().stream()
                .filter(seat -> seat.getStatus() == status)
                .count();
    }

    public double getOccupancyPercentage() {
        if (seats.isEmpty()) {
            return 0.0;
        }
        long reserved = countByStatus(SeatStatus.RESERVED);
        return (reserved * 100.0) / seats.size();
    }

    public Optional<Seat> findSeat(String seatNumber) {
        if (seatNumber == null || seatNumber.trim().isEmpty()) {
            return Optional.empty();
        }
        String normalized = seatNumber.trim().toUpperCase(Locale.ENGLISH);
        return Optional.ofNullable(seats.get(normalized));
    }

    public String getSeatMap() {
        StringBuilder sb = new StringBuilder();
        sb.append("=== Seat Map: ").append(sessionId).append(" - ").append(movie.title())
                .append(" (").append(hallName).append(", ").append(dateTime)
                .append(", Price: ").append(String.format(Locale.ENGLISH, "%.2f", ticketPrice))
                .append(") ===\n");
        sb.append("            [ SCREEN ]\n");
        sb.append("----------------------------------\n");

        boolean wideLabels = seats.keySet().stream().anyMatch(code -> code.length() > 2);

        char currentRow = '\0';
        for (Seat seat : seats.values()) {
            char rowLetter = seat.getSeatNumber().charAt(0);
            if (rowLetter != currentRow) {
                if (currentRow != '\0') {
                    sb.append("\n");
                }
                sb.append("Row ").append(rowLetter).append(":");
                currentRow = rowLetter;
            }

            String symbol = switch (seat.getStatus()) {
                case AVAILABLE -> "[O]";
                case RESERVED -> "[X]";
                case BLOCKED -> "[-]";
            };
            String label = wideLabels ? String.format("%-3s", seat.getSeatNumber()) : seat.getSeatNumber();
            sb.append("  ").append(symbol).append(" ").append(label);
        }

        sb.append("\n----------------------------------\n");
        sb.append("Legend: [O] Available  [X] Reserved  [-] Blocked");
        return sb.toString();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Session other)) {
            return false;
        }
        return sessionId.equals(other.sessionId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(sessionId);
    }

    @Override
    public String toString() {
        return "[" + sessionId + "] " + movie.title()
                + " (" + movie.genre() + ", " + movie.durationMinutes() + " min)"
                + " | Hall: " + hallName
                + " | Date/Time: " + dateTime
                + " | Price: " + String.format(Locale.ENGLISH, "%.2f", ticketPrice)
                + " | Available: " + getAvailableSeats().size() + "/" + seats.size();
    }
}
