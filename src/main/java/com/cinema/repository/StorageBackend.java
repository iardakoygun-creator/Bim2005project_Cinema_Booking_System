package com.cinema.repository;

import com.cinema.model.Booking;
import com.cinema.model.Movie;
import com.cinema.model.Session;
import com.cinema.model.WaitlistEntry;

import java.io.IOException;
import java.util.Deque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Storage abstraction unifying CSV file persistence and optional H2 JDBC persistence.
 */
public interface StorageBackend extends AutoCloseable {
    Repository<Movie, String> movieRepository();

    Repository<Session, String> sessionRepository();

    Repository<Booking, String> bookingRepository();

    String modeName();

    boolean hasExistingData();

    void load(AtomicInteger bookingCounter, AtomicInteger waitlistCounter, Deque<WaitlistEntry> waitlist) throws IOException;

    void save(int bookingCounter, int waitlistCounter, Deque<WaitlistEntry> waitlist) throws IOException;

    default void saveWaitlist(Deque<WaitlistEntry> waitlist) {
        // Optional hook for DB backends that store waitlist incrementally.
    }

    default void saveCounters(int bookingCounter, int waitlistCounter) {
        // Optional hook for DB backends that store counters incrementally.
    }

    /**
     * Runs a core business operation atomically (JDBC transaction with commit/rollback in DB mode).
     */
    default <R> R runInTransaction(Supplier<R> action) {
        return action.get();
    }

    @Override
    default void close() {
        // Nothing to close by default.
    }
}
