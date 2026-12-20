package com.cinema.service;

import com.cinema.model.Booking;
import com.cinema.model.Movie;
import com.cinema.model.Seat;
import com.cinema.model.SeatStatus;
import com.cinema.model.Session;
import com.cinema.model.WaitlistEntry;
import com.cinema.repository.Repository;
import com.cinema.repository.StorageBackend;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

/**
 * Core business service coordinating movies, sessions, seat reservations, cancellations,
 * waitlist entries, search/filtering, and persistence.
 */
public class CinemaManager {
    public static final int MAX_SEATS_PER_BOOKING = 10;

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter
            .ofPattern("uuuu-MM-dd HH:mm", Locale.ENGLISH)
            .withResolverStyle(ResolverStyle.STRICT);

    private final StorageBackend storage;
    private final Repository<Movie, String> movieRepo;
    private final Repository<Session, String> sessionRepo;
    private final Repository<Booking, String> bookingRepo;
    private final Deque<WaitlistEntry> waitlist = new ArrayDeque<>();

    private final AtomicInteger bookingCounter = new AtomicInteger(101);
    private final AtomicInteger waitlistCounter = new AtomicInteger(1);
    private final AtomicBoolean dirty = new AtomicBoolean(false);
    private final Object bookingLock = new Object();

    private final double defaultTicketPrice;

    public CinemaManager(StorageBackend storage) {
        this(storage, 150.00);
    }

    public CinemaManager(StorageBackend storage, double defaultTicketPrice) {
        this.storage = storage;
        this.movieRepo = storage.movieRepository();
        this.sessionRepo = storage.sessionRepository();
        this.bookingRepo = storage.bookingRepository();
        this.defaultTicketPrice = defaultTicketPrice;
    }

    public StorageBackend getStorage() {
        return storage;
    }

    public double getDefaultTicketPrice() {
        return defaultTicketPrice;
    }

    public boolean isDirty() {
        return dirty.get();
    }

    private void markDirty() {
        dirty.set(true);
    }

    public void loadOrInitializeSampleData() throws IOException {
        if (storage.hasExistingData()) {
            storage.load(bookingCounter, waitlistCounter, waitlist);
            dirty.set(false);
        } else {
            initializeSampleData();
            saveNow();
        }
    }

    public void loadData() throws IOException {
        storage.load(bookingCounter, waitlistCounter, waitlist);
        dirty.set(false);
    }

    public synchronized void saveNow() throws IOException {
        storage.save(bookingCounter.get(), waitlistCounter.get(), new ArrayDeque<>(waitlist));
        dirty.set(false);
    }

    public void initializeSampleData() {
        if (movieRepo.count() > 0 || sessionRepo.count() > 0) {
            return;
        }

        Movie avengers = addMovie("M1", "Avengers: Doomsday", "Action/Sci-Fi", 165);
        Movie duneThree = addMovie("M2", "Dune: Part Three", "Sci-Fi", 166);
        Movie spiderMan = addMovie("M3", "Spider-Man: Brand New Day", "Action", 148);

        String dayOne = LocalDate.now().plusDays(1).toString();
        String dayTwo = LocalDate.now().plusDays(2).toString();

        addSession("S1", avengers, "Hall 1", dayOne + " 18:00", 3, 4, defaultTicketPrice);
        addSession("S2", avengers, "Hall 2", dayOne + " 21:00", 3, 4, defaultTicketPrice);
        addSession("S3", duneThree, "Hall 1", dayTwo + " 19:30", 3, 4, defaultTicketPrice);
        addSession("S4", spiderMan, "Hall 2", dayTwo + " 21:00", 3, 4, defaultTicketPrice);

        // Pre-populate one reserved seat and one blocked seat in S1 for a realistic seat map
        reserveSeats("Eren Kesgin", "S1", List.of("C4"));
        updateSeatAvailability("S1", "B3", true);
    }

    // -------------------- Movie CRUD --------------------

    public List<Movie> getAllMovies() {
        return movieRepo.findAll().stream()
                .sorted(Comparator.comparing(Movie::movieId))
                .toList();
    }

    public Optional<Movie> findMovieById(String movieId) {
        return movieRepo.findById(movieId);
    }

    public Movie addMovie(String movieId, String title, String genre, int durationMinutes) {
        Movie movie = new Movie(movieId, title, genre, durationMinutes);
        if (movieRepo.existsById(movie.movieId())) {
            throw new IllegalArgumentException("Movie ID already exists: " + movie.movieId());
        }
        movieRepo.save(movie);
        markDirty();
        return movie;
    }

    public Movie updateMovie(String movieId, String newTitle, String newGenre, Integer newDurationMinutes) {
        Movie existing = findMovieById(movieId)
                .orElseThrow(() -> new IllegalArgumentException("Movie not found: " + movieId));

        String updatedTitle = (newTitle == null || newTitle.trim().isEmpty()) ? existing.title() : newTitle.trim();
        String updatedGenre = (newGenre == null || newGenre.trim().isEmpty()) ? existing.genre() : newGenre.trim();
        int updatedDuration = newDurationMinutes == null ? existing.durationMinutes() : newDurationMinutes;

        Movie updated = new Movie(existing.movieId(), updatedTitle, updatedGenre, updatedDuration);
        movieRepo.save(updated);

        // Refresh movie references and verify schedule conflicts if duration changed.
        if (updatedDuration != existing.durationMinutes()) {
            for (Session session : sessionRepo.findAll()) {
                if (session.getMovie().movieId().equalsIgnoreCase(existing.movieId())) {
                    Optional<Session> conflict = findScheduleConflict(
                            session.getHallName(), session.getDateTime(), updatedDuration, session.getSessionId());
                    if (conflict.isPresent()) {
                        movieRepo.save(existing);
                        throw new IllegalStateException("Updating duration causes a schedule conflict with session "
                                + conflict.get().getSessionId() + " in " + conflict.get().getHallName() + ".");
                    }
                }
            }
        }

        for (Session session : sessionRepo.findAll()) {
            if (session.getMovie().movieId().equalsIgnoreCase(existing.movieId())) {
                session.setMovie(updated);
                sessionRepo.save(session);
            }
        }

        markDirty();
        return updated;
    }

    public boolean removeMovie(String movieId) {
        Optional<Movie> movieOpt = findMovieById(movieId);
        if (movieOpt.isEmpty()) {
            return false;
        }
        Movie movie = movieOpt.get();

        Optional<Session> referencing = sessionRepo.findAll().stream()
                .filter(s -> s.getMovie().movieId().equalsIgnoreCase(movie.movieId()))
                .findFirst();
        if (referencing.isPresent()) {
            throw new IllegalStateException("Movie " + movie.movieId()
                    + " cannot be deleted because it is used by session " + referencing.get().getSessionId() + ".");
        }

        boolean deleted = movieRepo.deleteById(movie.movieId());
        if (deleted) {
            markDirty();
        }
        return deleted;
    }

    public List<Movie> searchMovies(String genreFilter, String titleFilter,
                                    Integer minDuration, Integer maxDuration, String sortBy) {
        Predicate<Movie> predicate = m -> true;
        if (genreFilter != null && !genreFilter.trim().isEmpty()) {
            String g = genreFilter.trim().toLowerCase(Locale.ENGLISH);
            predicate = predicate.and(m -> m.genre().toLowerCase(Locale.ENGLISH).contains(g));
        }
        if (titleFilter != null && !titleFilter.trim().isEmpty()) {
            String t = titleFilter.trim().toLowerCase(Locale.ENGLISH);
            predicate = predicate.and(m -> m.title().toLowerCase(Locale.ENGLISH).contains(t));
        }
        if (minDuration != null) {
            predicate = predicate.and(m -> m.durationMinutes() >= minDuration);
        }
        if (maxDuration != null) {
            predicate = predicate.and(m -> m.durationMinutes() <= maxDuration);
        }

        Comparator<Movie> comparator = "duration".equalsIgnoreCase(sortBy)
                ? Comparator.comparingInt(Movie::durationMinutes).thenComparing(Movie::title)
                : "title".equalsIgnoreCase(sortBy)
                ? Comparator.comparing(Movie::title, String.CASE_INSENSITIVE_ORDER)
                : Comparator.comparing(Movie::movieId);

        return movieRepo.findAll().stream()
                .filter(predicate)
                .sorted(comparator)
                .toList();
    }

    // -------------------- Session CRUD --------------------

    public List<Session> getAllSessions() {
        return sessionRepo.findAll().stream()
                .sorted(Comparator.comparing(Session::getSessionId))
                .toList();
    }

    public Optional<Session> findSessionById(String sessionId) {
        return sessionRepo.findById(sessionId);
    }

    public Session addSession(String sessionId, Movie movie, String hallName, String dateTime, int rows, int cols) {
        return addSession(sessionId, movie, hallName, dateTime, rows, cols, defaultTicketPrice);
    }

    public Session addSession(String sessionId, Movie movie, String hallName, String dateTime,
                              int rows, int cols, double ticketPrice) {
        if (movie == null) {
            throw new IllegalArgumentException("Movie cannot be null.");
        }
        if (dateTime == null || dateTime.trim().isEmpty()) {
            throw new IllegalArgumentException("Date/time cannot be empty.");
        }
        String cleanDateTime = dateTime.trim();
        if (!isValidDateTime(cleanDateTime)) {
            throw new IllegalArgumentException("Invalid date/time format. Use YYYY-MM-DD HH:MM (e.g., 2026-12-24 20:00).");
        }
        if (isPastDateTime(cleanDateTime)) {
            throw new IllegalArgumentException("Date/time cannot be in the past. Please enter a future date/time.");
        }

        Session candidate = new Session(sessionId, movie, hallName, cleanDateTime, rows, cols, ticketPrice);
        if (sessionRepo.existsById(candidate.getSessionId())) {
            throw new IllegalArgumentException("Session ID already exists: " + candidate.getSessionId());
        }

        Optional<Session> conflict = findScheduleConflict(
                candidate.getHallName(), cleanDateTime, movie.durationMinutes(), null);
        if (conflict.isPresent()) {
            Session c = conflict.get();
            throw new IllegalStateException("Schedule conflict: " + c.getHallName()
                    + " is already booked by session " + c.getSessionId()
                    + " (" + c.getMovie().title() + ", " + c.getDateTime()
                    + ", " + c.getMovie().durationMinutes() + " min).");
        }

        sessionRepo.save(candidate);
        markDirty();
        return candidate;
    }

    public boolean updateSessionTime(String sessionId, String newDateTime) {
        if (newDateTime == null || newDateTime.trim().isEmpty()) {
            return false;
        }
        Optional<Session> sessionOpt = findSessionById(sessionId);
        if (sessionOpt.isEmpty()) {
            return false;
        }
        Session session = sessionOpt.get();
        updateSession(session.getSessionId(), null, newDateTime, null);
        return true;
    }

    public Session updateSession(String sessionId, String newHallName, String newDateTime, Double newPrice) {
        Session session = findSessionById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("Session not found: " + sessionId));

        String targetHall = (newHallName == null || newHallName.trim().isEmpty())
                ? session.getHallName()
                : newHallName.trim();
        String targetTime = (newDateTime == null || newDateTime.trim().isEmpty())
                ? session.getDateTime()
                : newDateTime.trim();

        if (newDateTime != null && !newDateTime.trim().isEmpty()) {
            if (!isValidDateTime(targetTime)) {
                throw new IllegalArgumentException("Invalid date/time format. Use YYYY-MM-DD HH:MM (e.g., 2026-12-24 20:00).");
            }
            if (isPastDateTime(targetTime)) {
                throw new IllegalArgumentException("Date/time cannot be in the past. Please enter a future date/time.");
            }
        }

        Optional<Session> conflict = findScheduleConflict(
                targetHall, targetTime, session.getMovie().durationMinutes(), session.getSessionId());
        if (conflict.isPresent()) {
            Session c = conflict.get();
            throw new IllegalStateException("Schedule conflict: " + c.getHallName()
                    + " is already booked by session " + c.getSessionId()
                    + " (" + c.getMovie().title() + ", " + c.getDateTime()
                    + ", " + c.getMovie().durationMinutes() + " min).");
        }

        session.setHallName(targetHall);
        session.setDateTime(targetTime);
        if (newPrice != null) {
            session.setTicketPrice(newPrice);
        }
        sessionRepo.save(session);
        markDirty();
        return session;
    }

    public boolean removeSession(String sessionId) {
        Optional<Session> sessionOpt = findSessionById(sessionId);
        if (sessionOpt.isEmpty()) {
            return false;
        }
        Session session = sessionOpt.get();

        boolean hasActiveBooking = bookingRepo.findAll().stream()
                .anyMatch(b -> b.isActive() && b.getSession().getSessionId().equalsIgnoreCase(session.getSessionId()));
        if (hasActiveBooking) {
            throw new IllegalStateException("Session " + session.getSessionId()
                    + " cannot be deleted because it has active booking(s).");
        }

        bookingRepo.findAll().stream()
                .filter(b -> b.getSession().getSessionId().equalsIgnoreCase(session.getSessionId()))
                .map(Booking::getBookingId)
                .forEach(bookingRepo::deleteById);

        synchronized (waitlist) {
            waitlist.removeIf(w -> w.sessionId().equalsIgnoreCase(session.getSessionId()));
            storage.saveWaitlist(waitlist);
        }

        boolean deleted = sessionRepo.deleteById(session.getSessionId());
        if (deleted) {
            markDirty();
        }
        return deleted;
    }

    public List<Session> searchSessions(String movieIdFilter, String hallFilter,
                                        String datePrefixFilter, Integer minAvailable, String sortBy) {
        Predicate<Session> predicate = s -> true;
        if (movieIdFilter != null && !movieIdFilter.trim().isEmpty()) {
            String target = movieIdFilter.trim().toLowerCase(Locale.ENGLISH);
            predicate = predicate.and(s -> s.getMovie().movieId().equalsIgnoreCase(target)
                    || s.getMovie().title().toLowerCase(Locale.ENGLISH).contains(target));
        }
        if (hallFilter != null && !hallFilter.trim().isEmpty()) {
            String h = hallFilter.trim().toLowerCase(Locale.ENGLISH);
            predicate = predicate.and(s -> s.getHallName().toLowerCase(Locale.ENGLISH).contains(h));
        }
        if (datePrefixFilter != null && !datePrefixFilter.trim().isEmpty()) {
            String d = datePrefixFilter.trim();
            predicate = predicate.and(s -> s.getDateTime().startsWith(d));
        }
        if (minAvailable != null) {
            predicate = predicate.and(s -> s.getAvailableSeats().size() >= minAvailable);
        }

        Comparator<Session> comparator = "available".equalsIgnoreCase(sortBy)
                ? Comparator.comparingInt((Session s) -> s.getAvailableSeats().size()).reversed()
                : "time".equalsIgnoreCase(sortBy)
                ? Comparator.comparing(Session::getDateTime).thenComparing(Session::getHallName)
                : Comparator.comparing(Session::getSessionId);

        return sessionRepo.findAll().stream()
                .filter(predicate)
                .sorted(comparator)
                .toList();
    }

    // -------------------- Booking & Seat Core Process --------------------

    public Booking reserveSeats(String customerName, String sessionId, List<String> seatNumbers) {
        if (customerName == null || customerName.trim().isEmpty()) {
            throw new IllegalArgumentException("Customer name cannot be empty.");
        }
        if (seatNumbers == null || seatNumbers.isEmpty()) {
            throw new IllegalArgumentException("At least one seat must be selected.");
        }
        if (seatNumbers.size() > MAX_SEATS_PER_BOOKING) {
            throw new IllegalArgumentException("A single booking cannot exceed " + MAX_SEATS_PER_BOOKING + " seats.");
        }

        synchronized (bookingLock) {
            return storage.runInTransaction(() -> {
                Session session = findSessionById(sessionId)
                        .orElseThrow(() -> new IllegalArgumentException("Session not found: " + sessionId));

                // Validate existence and uniqueness (preserving order with LinkedHashSet)
                Set<String> seenSeats = new LinkedHashSet<>();
                List<Seat> seatsToReserve = new ArrayList<>();
                for (String rawSeat : seatNumbers) {
                    if (rawSeat == null || rawSeat.trim().isEmpty()) {
                        throw new IllegalArgumentException("Seat number cannot be empty.");
                    }
                    String cleanSeat = rawSeat.trim().toUpperCase(Locale.ENGLISH);
                    Seat seat = session.findSeat(cleanSeat)
                            .orElseThrow(() -> new IllegalArgumentException(
                                    "Seat does not exist in session " + session.getSessionId() + ": " + cleanSeat));
                    if (!seenSeats.add(seat.getSeatNumber())) {
                        throw new IllegalArgumentException("Duplicate seat in request: " + seat.getSeatNumber());
                    }
                    seatsToReserve.add(seat);
                }

                // Check availability before mutating any seat (atomic all-or-nothing)
                for (Seat seat : seatsToReserve) {
                    if (!seat.isAvailable()) {
                        throw new IllegalStateException("Seat " + seat.getSeatNumber()
                                + " is not available (" + seat.getStatus() + ").");
                    }
                }

                seatsToReserve.forEach(Seat::reserve);

                String bookingId = "BK-" + bookingCounter.getAndIncrement();
                Booking booking = new Booking(bookingId, customerName.trim(), session, seatsToReserve);

                sessionRepo.save(session);
                bookingRepo.save(booking);
                storage.saveCounters(bookingCounter.get(), waitlistCounter.get());
                markDirty();
                return booking;
            });
        }
    }

    public List<Booking> getAllBookings() {
        return bookingRepo.findAll().stream()
                .sorted(Comparator.comparing(Booking::getBookingId))
                .toList();
    }

    public Optional<Booking> findBookingById(String bookingId) {
        return bookingRepo.findById(bookingId);
    }

    public List<Booking> searchBookings(String customerFilter, String sessionFilter, Boolean activeFilter) {
        Predicate<Booking> predicate = b -> true;
        if (customerFilter != null && !customerFilter.trim().isEmpty()) {
            String c = customerFilter.trim().toLowerCase(Locale.ENGLISH);
            predicate = predicate.and(b -> b.getCustomerName().toLowerCase(Locale.ENGLISH).contains(c));
        }
        if (sessionFilter != null && !sessionFilter.trim().isEmpty()) {
            String s = sessionFilter.trim();
            predicate = predicate.and(b -> b.getSession().getSessionId().equalsIgnoreCase(s));
        }
        if (activeFilter != null) {
            predicate = predicate.and(b -> b.isActive() == activeFilter);
        }
        return bookingRepo.findAll().stream()
                .filter(predicate)
                .sorted(Comparator.comparing(Booking::getBookingId))
                .toList();
    }

    public boolean cancelBooking(String bookingId) {
        synchronized (bookingLock) {
            return storage.runInTransaction(() -> {
                Optional<Booking> bookingOpt = findBookingById(bookingId);
                if (bookingOpt.isEmpty() || !bookingOpt.get().isActive()) {
                    return false;
                }
                Booking booking = bookingOpt.get();
                booking.cancel();
                sessionRepo.save(booking.getSession());
                bookingRepo.save(booking);
                markDirty();
                return true;
            });
        }
    }

    public boolean updateSeatAvailability(String sessionId, String seatNumber, boolean block) {
        synchronized (bookingLock) {
            return storage.runInTransaction(() -> {
                Optional<Session> sessionOpt = findSessionById(sessionId);
                if (sessionOpt.isEmpty()) {
                    return false;
                }
                Session session = sessionOpt.get();
                Optional<Seat> seatOpt = session.findSeat(seatNumber);
                if (seatOpt.isEmpty()) {
                    return false;
                }
                Seat seat = seatOpt.get();

                if (block) {
                    if (!seat.isAvailable()) {
                        return false;
                    }
                    seat.block();
                } else {
                    if (seat.getStatus() != SeatStatus.BLOCKED) {
                        return false;
                    }
                    seat.unblock();
                }
                sessionRepo.save(session);
                markDirty();
                return true;
            });
        }
    }

    public List<Seat> updateSeatsAvailability(String sessionId, List<String> seatNumbers, boolean block) {
        if (seatNumbers == null || seatNumbers.isEmpty()) {
            throw new IllegalArgumentException("At least one seat must be selected.");
        }

        synchronized (bookingLock) {
            return storage.runInTransaction(() -> {
                Session session = findSessionById(sessionId)
                        .orElseThrow(() -> new IllegalArgumentException("Session not found: " + sessionId));

                Set<String> seen = new LinkedHashSet<>();
                List<Seat> targetSeats = new ArrayList<>();
                for (String rawSeat : seatNumbers) {
                    if (rawSeat == null || rawSeat.trim().isEmpty()) {
                        throw new IllegalArgumentException("Seat number cannot be empty.");
                    }
                    String cleanSeat = rawSeat.trim().toUpperCase(Locale.ENGLISH);
                    Seat seat = session.findSeat(cleanSeat)
                            .orElseThrow(() -> new IllegalArgumentException(
                                    "Seat does not exist in session " + session.getSessionId() + ": " + cleanSeat));
                    if (!seen.add(seat.getSeatNumber())) {
                        throw new IllegalArgumentException("Duplicate seat in request: " + seat.getSeatNumber());
                    }
                    targetSeats.add(seat);
                }

                for (Seat seat : targetSeats) {
                    if (block && !seat.isAvailable()) {
                        throw new IllegalStateException("Cannot block seat " + seat.getSeatNumber()
                                + " because its current status is " + seat.getStatus() + ".");
                    }
                    if (!block && seat.getStatus() != SeatStatus.BLOCKED) {
                        throw new IllegalStateException("Cannot unblock seat " + seat.getSeatNumber()
                                + " because its current status is " + seat.getStatus() + ".");
                    }
                }

                for (Seat seat : targetSeats) {
                    if (block) {
                        seat.block();
                    } else {
                        seat.unblock();
                    }
                }

                sessionRepo.save(session);
                markDirty();
                return targetSeats;
            });
        }
    }

    // -------------------- Waitlist (ArrayDeque FIFO) --------------------

    public WaitlistEntry addToWaitlist(String sessionId, String customerName, int seatCount) {
        Session session = findSessionById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("Session not found: " + sessionId));
        String entryId = "WL-" + waitlistCounter.getAndIncrement();
        WaitlistEntry entry = new WaitlistEntry(entryId, session.getSessionId(), customerName, seatCount, LocalDateTime.now());
        synchronized (waitlist) {
            waitlist.addLast(entry);
            storage.saveWaitlist(waitlist);
            storage.saveCounters(bookingCounter.get(), waitlistCounter.get());
        }
        markDirty();
        return entry;
    }

    public List<WaitlistEntry> getWaitlist() {
        synchronized (waitlist) {
            return new ArrayList<>(waitlist);
        }
    }

    public Optional<WaitlistEntry> findNextMatchingWaitlist(String sessionId) {
        Optional<Session> sessionOpt = findSessionById(sessionId);
        if (sessionOpt.isEmpty()) {
            return Optional.empty();
        }
        int available = sessionOpt.get().getAvailableSeats().size();
        synchronized (waitlist) {
            return waitlist.stream()
                    .filter(w -> w.sessionId().equalsIgnoreCase(sessionId) && w.seatCount() <= available)
                    .findFirst();
        }
    }

    // -------------------- Schedule & Date Validation --------------------

    public static boolean isValidDateTime(String dateTime) {
        if (dateTime == null || dateTime.trim().isEmpty()) {
            return false;
        }
        try {
            LocalDateTime.parse(dateTime.trim(), DATE_TIME_FORMATTER);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    public static boolean isPastDateTime(String dateTime) {
        if (dateTime == null || dateTime.trim().isEmpty()) {
            return false;
        }
        try {
            LocalDateTime parsed = LocalDateTime.parse(dateTime.trim(), DATE_TIME_FORMATTER);
            return parsed.isBefore(LocalDateTime.now());
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    public Optional<Session> findScheduleConflict(String hallName, String dateTime, int durationMinutes, String excludeSessionId) {
        if (hallName == null || dateTime == null || durationMinutes <= 0) {
            return Optional.empty();
        }
        LocalDateTime newStart;
        try {
            newStart = LocalDateTime.parse(dateTime.trim(), DATE_TIME_FORMATTER);
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
        LocalDateTime newEnd = newStart.plusMinutes(durationMinutes);
        String targetHall = hallName.trim();

        return sessionRepo.findAll().stream()
                .filter(existing -> excludeSessionId == null || !existing.getSessionId().equalsIgnoreCase(excludeSessionId.trim()))
                .filter(existing -> existing.getHallName().equalsIgnoreCase(targetHall))
                .filter(existing -> {
                    try {
                        LocalDateTime existingStart = LocalDateTime.parse(existing.getDateTime().trim(), DATE_TIME_FORMATTER);
                        LocalDateTime existingEnd = existingStart.plusMinutes(existing.getMovie().durationMinutes());
                        // Half-open overlap check: [newStart, newEnd) intersects [existingStart, existingEnd)
                        return newStart.isBefore(existingEnd) && existingStart.isBefore(newEnd);
                    } catch (DateTimeParseException e) {
                        return existing.getDateTime().trim().equalsIgnoreCase(dateTime.trim());
                    }
                })
                .findFirst();
    }
}
