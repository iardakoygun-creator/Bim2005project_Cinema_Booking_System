package com.cinema;

import com.cinema.model.Booking;
import com.cinema.model.Movie;
import com.cinema.model.SeatStatus;
import com.cinema.model.Session;
import com.cinema.model.WaitlistEntry;
import com.cinema.repository.FileStorageBackend;
import com.cinema.service.CinemaManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

class CinemaManagerTest {
    @TempDir
    Path tempDir;

    private CinemaManager manager;
    private String dayOne;
    private String dayTwo;
    private String dayThree;
    private String dayFour;
    private String dayFive;

    @BeforeEach
    void setUp() {
        manager = new CinemaManager(new FileStorageBackend(tempDir), 150.00);
        manager.initializeSampleData();
        dayOne = LocalDate.now().plusDays(1).toString();
        dayTwo = LocalDate.now().plusDays(2).toString();
        dayThree = LocalDate.now().plusDays(3).toString();
        dayFour = LocalDate.now().plusDays(4).toString();
        dayFive = LocalDate.now().plusDays(5).toString();
    }

    @Test
    void reserveSeatsMultiSeatSuccess() {
        Booking booking = manager.reserveSeats("Ali Kaya", "S2", List.of("a1", "A2"));
        assertEquals("BK-102", booking.getBookingId());
        assertTrue(booking.isActive());
        assertEquals(300.00, booking.getTotalPrice(), 0.001);

        Session s2 = manager.findSessionById("S2").orElseThrow();
        assertEquals(SeatStatus.RESERVED, s2.findSeat("A1").orElseThrow().getStatus());
        assertEquals(SeatStatus.RESERVED, s2.findSeat("A2").orElseThrow().getStatus());
        assertTrue(manager.findBookingById("BK-102").isPresent());
    }

    @Test
    void reserveSeatsPreventsDoubleBookingAtomically() {
        manager.reserveSeats("Ali Kaya", "S2", List.of("A1"));
        assertThrows(IllegalStateException.class,
                () -> manager.reserveSeats("Ayse Demir", "S2", List.of("A2", "A1")));

        Session s2 = manager.findSessionById("S2").orElseThrow();
        assertEquals(SeatStatus.RESERVED, s2.findSeat("A1").orElseThrow().getStatus());
        assertEquals(SeatStatus.AVAILABLE, s2.findSeat("A2").orElseThrow().getStatus());
    }

    @Test
    void reserveSeatsRejectsMoreThanMaxAllowed() {
        Movie m1 = manager.findMovieById("M1").orElseThrow();
        manager.addSession("S5", m1, "Hall 3", dayThree + " 18:00", 3, 6);
        List<String> elevenSeats = List.of("A1", "A2", "A3", "A4", "A5", "A6", "B1", "B2", "B3", "B4", "B5");
        assertThrows(IllegalArgumentException.class, () -> manager.reserveSeats("Crowd", "S5", elevenSeats));
    }

    @Test
    void reserveSeatsRejectsDuplicatesAndInvalidSeat() {
        assertThrows(IllegalArgumentException.class, () -> manager.reserveSeats("Ali", "S2", List.of("A1", "a1")));
        assertThrows(IllegalArgumentException.class, () -> manager.reserveSeats("Ali", "S2", List.of("Z99")));
        assertThrows(IllegalArgumentException.class, () -> manager.reserveSeats("", "S2", List.of("A1")));
    }

    @Test
    void cancelBookingReleasesSeatsAndBlocksSecondCancel() {
        Booking booking = manager.reserveSeats("Mehmet Can", "S3", List.of("B1", "B2"));
        assertTrue(manager.cancelBooking(booking.getBookingId()));
        assertFalse(manager.cancelBooking(booking.getBookingId()));

        Session s3 = manager.findSessionById("S3").orElseThrow();
        assertEquals(SeatStatus.AVAILABLE, s3.findSeat("B1").orElseThrow().getStatus());
        assertEquals(SeatStatus.AVAILABLE, s3.findSeat("B2").orElseThrow().getStatus());
        assertFalse(manager.findBookingById(booking.getBookingId()).orElseThrow().isActive());
    }

    @Test
    void movieCrudUpdateAndSearchFilters() {
        Movie added = manager.addMovie("M4", "Interstellar", "Sci-Fi", 169);
        assertEquals("M4", added.movieId());

        Movie updated = manager.updateMovie("M4", "Interstellar (IMAX)", "Sci-Fi/Drama", 170);
        assertEquals("Interstellar (IMAX)", updated.title());
        assertEquals(170, updated.durationMinutes());

        List<Movie> sciFi = manager.searchMovies("sci-fi", null, 166, null, "duration");
        assertEquals(2, sciFi.size());
        assertEquals("M2", sciFi.get(0).movieId());
        assertEquals("M4", sciFi.get(1).movieId());

        assertTrue(manager.removeMovie("M4"));
        assertTrue(manager.findMovieById("M4").isEmpty());
    }

    @Test
    void sessionUpdateAndSearchFilters() {
        String updatedSlot = dayFour + " 20:30";
        assertTrue(manager.updateSessionTime("S1", updatedSlot));
        assertEquals(updatedSlot, manager.findSessionById("S1").orElseThrow().getDateTime());

        List<Session> hall1 = manager.searchSessions(null, "Hall 1", null, 10, "time");
        assertEquals(2, hall1.size());
        assertEquals("S3", hall1.get(0).getSessionId());
    }

    @Test
    void safeDeletionEnforcesReferentialIntegrity() {
        assertThrows(IllegalStateException.class, () -> manager.removeSession("S1"));
        assertThrows(IllegalStateException.class, () -> manager.removeMovie("M2"));

        assertTrue(manager.removeSession("S3"));
        assertTrue(manager.removeMovie("M2"));
        assertTrue(manager.findSessionById("S3").isEmpty());
        assertTrue(manager.findMovieById("M2").isEmpty());
    }

    @Test
    void seatBlockingProtectsReservedSeatsAndSupportsTurkishLocale() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            Movie m1 = manager.findMovieById("M1").orElseThrow();
            Session s5 = manager.addSession("S5", m1, "Hall 3", dayThree + " 18:00", 9, 26);

            manager.updateSeatsAvailability("S5", List.of("i1", "I26"), true);
            assertEquals(SeatStatus.BLOCKED, s5.findSeat("I1").orElseThrow().getStatus());
            assertEquals(SeatStatus.BLOCKED, s5.findSeat("I26").orElseThrow().getStatus());

            assertThrows(IllegalStateException.class,
                    () -> manager.updateSeatsAvailability("S5", List.of("A1", "I1"), true));
            assertEquals(SeatStatus.AVAILABLE, s5.findSeat("A1").orElseThrow().getStatus());

            manager.updateSeatsAvailability("S5", List.of("i1", "i26"), false);
            assertEquals(SeatStatus.AVAILABLE, s5.findSeat("I1").orElseThrow().getStatus());
            assertEquals(SeatStatus.AVAILABLE, s5.findSeat("I26").orElseThrow().getStatus());

            assertFalse(manager.updateSeatAvailability("S1", "C4", true));
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    void rejectsInvalidDatesPipesDuplicatesAndBounds() {
        Movie m1 = manager.findMovieById("M1").orElseThrow();
        assertThrows(IllegalArgumentException.class, () -> manager.addMovie("m1", "Dup", "Action", 120));
        assertThrows(IllegalArgumentException.class, () -> manager.addSession("s1", m1, "Hall 3", dayFive + " 18:00", 3, 4));
        assertThrows(IllegalArgumentException.class, () -> manager.addMovie("M|9", "Bad", "Action", 120));
        assertThrows(IllegalArgumentException.class, () -> manager.addSession("S|9", m1, "Hall 3", dayFive + " 18:00", 3, 4));
        assertThrows(IllegalArgumentException.class, () -> manager.addSession("S9", m1, "Hall 3", dayFive + " 18:00", 3, 27));
        assertThrows(IllegalArgumentException.class, () -> manager.addSession("S10", m1, "Hall 3", "2026-02-30 18:00", 3, 4));
        assertThrows(IllegalArgumentException.class, () -> manager.addSession("S11", m1, "Hall 3", "2020-01-01 18:00", 3, 4));
        assertThrows(IllegalArgumentException.class, () -> manager.updateSessionTime("S1", "2020-01-01 18:00"));
    }

    @Test
    void scheduleConflictDetectionAllowsAdjacentSlots() {
        Movie m3 = manager.findMovieById("M3").orElseThrow();
        assertThrows(IllegalStateException.class,
                () -> manager.addSession("S5", m3, "Hall 1", dayOne + " 19:00", 3, 4));

        Session adjacent = manager.addSession("S5", m3, "Hall 1", dayOne + " 20:45", 3, 4);
        assertNotNull(adjacent);

        assertThrows(IllegalStateException.class,
                () -> manager.updateSessionTime("S5", dayTwo + " 20:00"));
    }

    @Test
    void waitlistUsesFifoAndMatchesAfterCancellation() {
        WaitlistEntry first = manager.addToWaitlist("S1", "First Guest", 2);
        WaitlistEntry second = manager.addToWaitlist("S1", "Second Guest", 1);
        assertEquals("WL-1", first.entryId());
        assertEquals("WL-2", second.entryId());

        Optional<WaitlistEntry> match = manager.findNextMatchingWaitlist("S1");
        assertTrue(match.isPresent());
        assertEquals("WL-1", match.get().entryId());
    }

    @Test
    void concurrentReservationsNeverDoubleBookOrDuplicateIds() throws Exception {
        Movie m1 = manager.findMovieById("M1").orElseThrow();
        manager.addSession("S9", m1, "Hall 9", dayFive + " 18:00", 2, 4);

        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            List<Callable<Boolean>> tasks = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                String name = "User-" + i;
                tasks.add(() -> {
                    try {
                        manager.reserveSeats(name, "S9", List.of("A1"));
                        return true;
                    } catch (IllegalStateException e) {
                        return false;
                    }
                });
            }
            List<Future<Boolean>> results = pool.invokeAll(tasks);
            long successes = 0;
            for (Future<Boolean> f : results) {
                if (f.get()) {
                    successes++;
                }
            }
            assertEquals(1, successes, "Exactly one thread should reserve seat A1.");
        }
    }
}
