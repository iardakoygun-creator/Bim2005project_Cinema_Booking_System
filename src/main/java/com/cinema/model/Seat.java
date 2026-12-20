package com.cinema.model;

import java.util.Locale;
import java.util.Objects;

/**
 * Represents a single seat inside a cinema session with controlled state transitions.
 */
public class Seat {
    private final String seatNumber;
    private SeatStatus status;

    public Seat(String seatNumber) {
        this(seatNumber, SeatStatus.AVAILABLE);
    }

    public Seat(String seatNumber, SeatStatus status) {
        if (seatNumber == null || seatNumber.trim().isEmpty()) {
            throw new IllegalArgumentException("Seat number cannot be empty.");
        }
        this.seatNumber = seatNumber.trim().toUpperCase(Locale.ENGLISH);
        this.status = status == null ? SeatStatus.AVAILABLE : status;
    }

    public String getSeatNumber() {
        return seatNumber;
    }

    public SeatStatus getStatus() {
        return status;
    }

    public boolean isAvailable() {
        return status == SeatStatus.AVAILABLE;
    }

    public void reserve() {
        if (!isAvailable()) {
            throw new IllegalStateException("Seat " + seatNumber + " is not available (" + status + ").");
        }
        this.status = SeatStatus.RESERVED;
    }

    public void release() {
        if (status == SeatStatus.RESERVED) {
            this.status = SeatStatus.AVAILABLE;
        }
    }

    public void block() {
        if (!isAvailable()) {
            throw new IllegalStateException("Only available seats can be blocked (seat " + seatNumber + " is " + status + ").");
        }
        this.status = SeatStatus.BLOCKED;
    }

    public void unblock() {
        if (status != SeatStatus.BLOCKED) {
            throw new IllegalStateException("Only blocked seats can be unblocked (seat " + seatNumber + " is " + status + ").");
        }
        this.status = SeatStatus.AVAILABLE;
    }

    /**
     * Used only when restoring persisted state from storage.
     */
    public void restoreStatus(SeatStatus status) {
        this.status = Objects.requireNonNull(status, "Seat status cannot be null.");
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Seat other)) {
            return false;
        }
        return seatNumber.equals(other.seatNumber);
    }

    @Override
    public int hashCode() {
        return Objects.hash(seatNumber);
    }

    @Override
    public String toString() {
        return seatNumber + " (" + status + ")";
    }
}
