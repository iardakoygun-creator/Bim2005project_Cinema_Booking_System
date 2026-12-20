package com.cinema.model;

import com.cinema.annotation.NotBlank;
import com.cinema.annotation.Validator;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Reservation record linking a customer, a screening {@link Session}, and one or more reserved {@link Seat}s.
 */
public class Booking {
    private static final DateTimeFormatter CREATED_FORMATTER = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ENGLISH);

    @NotBlank(message = "Booking ID cannot be empty.")
    private final String bookingId;

    @NotBlank(message = "Customer name cannot be empty.")
    private final String customerName;

    private final Session session;
    private final List<Seat> reservedSeats;
    private final double totalPrice;
    private final LocalDateTime createdAt;
    private boolean active;

    public Booking(String bookingId, String customerName, Session session, List<Seat> reservedSeats,
                   double totalPrice, LocalDateTime createdAt, boolean active) {
        this.bookingId = bookingId == null ? null : bookingId.trim().toUpperCase(Locale.ENGLISH);
        this.customerName = customerName == null ? null : customerName.trim();
        this.session = Objects.requireNonNull(session, "Session cannot be null.");
        this.reservedSeats = new ArrayList<>(Objects.requireNonNull(reservedSeats, "Reserved seats cannot be null."));
        if (this.reservedSeats.isEmpty()) {
            throw new IllegalArgumentException("Booking must include at least one seat.");
        }
        this.totalPrice = totalPrice;
        this.createdAt = createdAt == null ? LocalDateTime.now() : createdAt;
        this.active = active;
        Validator.validate(this);
    }

    public Booking(String bookingId, String customerName, Session session, List<Seat> reservedSeats) {
        this(bookingId, customerName, session, reservedSeats,
                reservedSeats.size() * session.getTicketPrice(), LocalDateTime.now(), true);
    }

    public String getBookingId() {
        return bookingId;
    }

    public String getCustomerName() {
        return customerName;
    }

    public Session getSession() {
        return session;
    }

    public List<Seat> getReservedSeats() {
        return new ArrayList<>(reservedSeats);
    }

    public List<String> getSeatNumbers() {
        return reservedSeats.stream()
                .map(Seat::getSeatNumber)
                .toList();
    }

    public double getTotalPrice() {
        return totalPrice;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public String getFormattedCreatedAt() {
        return createdAt.format(CREATED_FORMATTER);
    }

    public boolean isActive() {
        return active;
    }

    public void cancel() {
        if (!active) {
            return;
        }
        this.active = false;
        reservedSeats.forEach(Seat::release);
    }

    public String getBookingSummary() {
        String seatList = reservedSeats.stream()
                .map(Seat::getSeatNumber)
                .collect(Collectors.joining(", "));
        String statusText = active ? "ACTIVE" : "CANCELLED";

        return String.format(Locale.ENGLISH, """
                ----------------------------------
                Booking ID : %s
                Status     : %s
                Customer   : %s
                Session    : %s
                Movie      : %s (%s, %d min)
                Hall       : %s
                Date/Time  : %s
                Seats      : %s
                Total Price: %.2f
                Created At : %s
                ----------------------------------""",
                bookingId,
                statusText,
                customerName,
                session.getSessionId(),
                session.getMovie().title(),
                session.getMovie().genre(),
                session.getMovie().durationMinutes(),
                session.getHallName(),
                session.getDateTime(),
                seatList,
                totalPrice,
                getFormattedCreatedAt()
        );
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Booking other)) {
            return false;
        }
        return bookingId.equals(other.bookingId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(bookingId);
    }

    @Override
    public String toString() {
        String seatList = reservedSeats.stream()
                .map(Seat::getSeatNumber)
                .collect(Collectors.joining(", "));
        String statusText = active ? "ACTIVE   " : "CANCELLED";
        return "[" + bookingId + "] " + statusText
                + " | Customer: " + customerName
                + " | Session: " + session.getSessionId()
                + " (" + session.getMovie().title() + ", " + session.getDateTime() + ")"
                + " | Seats: " + seatList
                + " | Total: " + String.format(Locale.ENGLISH, "%.2f", totalPrice);
    }
}
