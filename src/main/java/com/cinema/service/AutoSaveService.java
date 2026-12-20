package com.cinema.service;

import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Background auto-save service powered by a {@link ScheduledExecutorService} daemon thread.
 * Periodically persists dirty state and performs a clean shutdown on exit.
 */
public class AutoSaveService implements AutoCloseable {
    private final CinemaManager manager;
    private final long intervalSeconds;
    private final ScheduledExecutorService scheduler;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public AutoSaveService(CinemaManager manager, long intervalSeconds) {
        if (intervalSeconds <= 0) {
            throw new IllegalArgumentException("Auto-save interval must be positive.");
        }
        this.manager = manager;
        this.intervalSeconds = intervalSeconds;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "cinema-auto-save");
            thread.setDaemon(true);
            return thread;
        });
    }

    public long getIntervalSeconds() {
        return intervalSeconds;
    }

    public void start() {
        if (running.compareAndSet(false, true)) {
            scheduler.scheduleAtFixedRate(this::autoSaveTick, intervalSeconds, intervalSeconds, TimeUnit.SECONDS);
        }
    }

    private void autoSaveTick() {
        if (!manager.isDirty()) {
            return;
        }
        try {
            manager.saveNow();
        } catch (IOException e) {
            System.err.println("[Auto-save error] " + e.getMessage());
        }
    }

    public boolean isRunning() {
        return running.get() && !scheduler.isShutdown();
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
        try {
            if (manager.isDirty()) {
                manager.saveNow();
            }
        } catch (IOException e) {
            System.err.println("[Shutdown save error] " + e.getMessage());
        }
    }
}
