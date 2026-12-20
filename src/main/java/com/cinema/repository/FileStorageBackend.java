package com.cinema.repository;

import com.cinema.model.Booking;
import com.cinema.model.Movie;
import com.cinema.model.Seat;
import com.cinema.model.SeatStatus;
import com.cinema.model.Session;
import com.cinema.model.WaitlistEntry;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * File-based persistence backend storing records as UTF-8 CSV files in a data directory.
 * Every write uses a temp file plus ATOMIC_MOVE via {@link CsvUtils#atomicWrite(Path, List)}.
 */
public class FileStorageBackend implements StorageBackend {
    private static final String MOVIES_FILE = "movies.csv";
    private static final String SESSIONS_FILE = "sessions.csv";
    private static final String BOOKINGS_FILE = "bookings.csv";
    private static final String WAITLIST_FILE = "waitlist.csv";
    private static final String COUNTERS_FILE = "counters.csv";

    private final Path dataDir;
    private final Repository<Movie, String> movieRepo = new InMemoryRepository<>(Movie::movieId);
    private final Repository<Session, String> sessionRepo = new InMemoryRepository<>(Session::getSessionId);
    private final Repository<Booking, String> bookingRepo = new InMemoryRepository<>(Booking::getBookingId);

    public FileStorageBackend(Path dataDir) {
        this.dataDir = dataDir;
    }

    public Path getDataDir() {
        return dataDir;
    }

    @Override
    public Repository<Movie, String> movieRepository() {
        return movieRepo;
    }

    @Override
    public Repository<Session, String> sessionRepository() {
        return sessionRepo;
    }

    @Override
    public Repository<Booking, String> bookingRepository() {
        return bookingRepo;
    }

    @Override
    public String modeName() {
        return "file (CSV in " + dataDir.toAbsolutePath().normalize() + ")";
    }

    @Override
    public boolean hasExistingData() {
        return Files.exists(dataDir.resolve(MOVIES_FILE))
                || Files.exists(dataDir.resolve(SESSIONS_FILE))
                || Files.exists(dataDir.resolve(BOOKINGS_FILE));
    }

    @Override
    public void load(AtomicInteger bookingCounter, AtomicInteger waitlistCounter, Deque<WaitlistEntry> waitlist)
            throws IOException {
        movieRepo.clear();
        sessionRepo.clear();
        bookingRepo.clear();
        waitlist.clear();

        loadCounters(bookingCounter, waitlistCounter);
        loadMovies();
        loadSessions();
        loadBookings();
        loadWaitlist(waitlist);
    }

    private void loadCounters(AtomicInteger bookingCounter, AtomicInteger waitlistCounter) throws IOException {
        List<String> lines = CsvUtils.readLines(dataDir.resolve(COUNTERS_FILE));
        for (int i = 0; i < lines.size(); i++) {
            List<String> cols = CsvUtils.parseLine(lines.get(i));
            if (i == 0 && cols.size() >= 2 && "key".equalsIgnoreCase(cols.get(0))) {
                continue;
            }
            if (cols.size() >= 2) {
                String key = cols.get(0).trim();
                int value = Integer.parseInt(cols.get(1).trim());
                if ("bookingCounter".equals(key)) {
                    bookingCounter.set(value);
                } else if ("waitlistCounter".equals(key)) {
                    waitlistCounter.set(value);
                }
            }
        }
    }

    private void loadMovies() throws IOException {
        List<String> lines = CsvUtils.readLines(dataDir.resolve(MOVIES_FILE));
        for (int i = 0; i < lines.size(); i++) {
            List<String> cols = CsvUtils.parseLine(lines.get(i));
            if (i == 0 && cols.size() >= 4 && "movieId".equalsIgnoreCase(cols.get(0))) {
                continue;
            }
            if (cols.size() >= 4) {
                Movie movie = new Movie(cols.get(0), cols.get(1), cols.get(2), Integer.parseInt(cols.get(3).trim()));
                movieRepo.save(movie);
            }
        }
    }

    private void loadSessions() throws IOException {
        List<String> lines = CsvUtils.readLines(dataDir.resolve(SESSIONS_FILE));
        for (int i = 0; i < lines.size(); i++) {
            List<String> cols = CsvUtils.parseLine(lines.get(i));
            if (i == 0 && cols.size() >= 7 && "sessionId".equalsIgnoreCase(cols.get(0))) {
                continue;
            }
            if (cols.size() >= 7) {
                Optional<Movie> movieOpt = movieRepo.findById(cols.get(1));
                if (movieOpt.isEmpty()) {
                    continue;
                }
                String sessionId = cols.get(0);
                String hall = cols.get(2);
                String dateTime = cols.get(3);
                int rows = Integer.parseInt(cols.get(4).trim());
                int colsCount = Integer.parseInt(cols.get(5).trim());
                double price = Double.parseDouble(cols.get(6).trim());
                Session session = new Session(sessionId, movieOpt.get(), hall, dateTime, rows, colsCount, price);

                if (cols.size() >= 8 && !cols.get(7).trim().isEmpty()) {
                    Arrays.stream(cols.get(7).split(";"))
                            .map(String::trim)
                            .filter(s -> !s.isEmpty())
                            .forEach(code -> session.findSeat(code).ifPresent(seat -> seat.restoreStatus(SeatStatus.BLOCKED)));
                }
                sessionRepo.save(session);
            }
        }
    }

    private void loadBookings() throws IOException {
        List<String> lines = CsvUtils.readLines(dataDir.resolve(BOOKINGS_FILE));
        List<Seat> seatsToReserve = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            List<String> cols = CsvUtils.parseLine(lines.get(i));
            if (i == 0 && cols.size() >= 7 && "bookingId".equalsIgnoreCase(cols.get(0))) {
                continue;
            }
            if (cols.size() >= 7) {
                Optional<Session> sessionOpt = sessionRepo.findById(cols.get(2));
                if (sessionOpt.isEmpty()) {
                    continue;
                }
                Session session = sessionOpt.get();
                boolean active = Boolean.parseBoolean(cols.get(3).trim());
                double totalPrice = Double.parseDouble(cols.get(4).trim());
                LocalDateTime createdAt = LocalDateTime.parse(cols.get(5).trim());
                List<Seat> bookingSeats = Arrays.stream(cols.get(6).split(";"))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .map(session::findSeat)
                        .flatMap(Optional::stream)
                        .toList();
                if (!bookingSeats.isEmpty()) {
                    Booking booking = new Booking(cols.get(0), cols.get(1), session, bookingSeats, totalPrice, createdAt, active);
                    bookingRepo.save(booking);
                    if (active) {
                        seatsToReserve.addAll(bookingSeats);
                    }
                }
            }
        }

        // Apply RESERVED states after reading all bookings so cancelled bookings cannot overwrite active ones.
        for (Seat seat : seatsToReserve) {
            if (seat.isAvailable()) {
                seat.restoreStatus(SeatStatus.RESERVED);
            }
        }
    }

    private void loadWaitlist(Deque<WaitlistEntry> waitlist) throws IOException {
        List<String> lines = CsvUtils.readLines(dataDir.resolve(WAITLIST_FILE));
        for (int i = 0; i < lines.size(); i++) {
            List<String> cols = CsvUtils.parseLine(lines.get(i));
            if (i == 0 && cols.size() >= 5 && "entryId".equalsIgnoreCase(cols.get(0))) {
                continue;
            }
            if (cols.size() >= 5) {
                waitlist.addLast(new WaitlistEntry(
                        cols.get(0),
                        cols.get(1),
                        cols.get(2),
                        Integer.parseInt(cols.get(3).trim()),
                        LocalDateTime.parse(cols.get(4).trim())
                ));
            }
        }
    }

    @Override
    public synchronized void save(int bookingCounter, int waitlistCounter, Deque<WaitlistEntry> waitlist)
            throws IOException {
        Files.createDirectories(dataDir);

        List<String> counterLines = List.of(
                CsvUtils.joinRow("key", "value"),
                CsvUtils.joinRow("bookingCounter", String.valueOf(bookingCounter)),
                CsvUtils.joinRow("waitlistCounter", String.valueOf(waitlistCounter))
        );
        CsvUtils.atomicWrite(dataDir.resolve(COUNTERS_FILE), counterLines);

        List<String> movieLines = new ArrayList<>();
        movieLines.add(CsvUtils.joinRow("movieId", "title", "genre", "durationMinutes"));
        movieRepo.findAll().stream()
                .sorted(Comparator.comparing(Movie::movieId))
                .map(m -> CsvUtils.joinRow(m.movieId(), m.title(), m.genre(), String.valueOf(m.durationMinutes())))
                .forEach(movieLines::add);
        CsvUtils.atomicWrite(dataDir.resolve(MOVIES_FILE), movieLines);

        List<String> sessionLines = new ArrayList<>();
        sessionLines.add(CsvUtils.joinRow("sessionId", "movieId", "hallName", "dateTime", "rows", "cols", "ticketPrice", "blockedSeats"));
        sessionRepo.findAll().stream()
                .sorted(Comparator.comparing(Session::getSessionId))
                .map(s -> {
                    String blocked = s.getSeats().stream()
                            .filter(seat -> seat.getStatus() == SeatStatus.BLOCKED)
                            .map(Seat::getSeatNumber)
                            .collect(Collectors.joining(";"));
                    return CsvUtils.joinRow(
                            s.getSessionId(),
                            s.getMovie().movieId(),
                            s.getHallName(),
                            s.getDateTime(),
                            String.valueOf(s.getRows()),
                            String.valueOf(s.getCols()),
                            String.format(Locale.ENGLISH, "%.2f", s.getTicketPrice()),
                            blocked
                    );
                })
                .forEach(sessionLines::add);
        CsvUtils.atomicWrite(dataDir.resolve(SESSIONS_FILE), sessionLines);

        List<String> bookingLines = new ArrayList<>();
        bookingLines.add(CsvUtils.joinRow("bookingId", "customerName", "sessionId", "active", "totalPrice", "createdAt", "seats"));
        bookingRepo.findAll().stream()
                .sorted(Comparator.comparing(Booking::getBookingId))
                .map(b -> CsvUtils.joinRow(
                        b.getBookingId(),
                        b.getCustomerName(),
                        b.getSession().getSessionId(),
                        String.valueOf(b.isActive()),
                        String.format(Locale.ENGLISH, "%.2f", b.getTotalPrice()),
                        b.getCreatedAt().toString(),
                        String.join(";", b.getSeatNumbers())
                ))
                .forEach(bookingLines::add);
        CsvUtils.atomicWrite(dataDir.resolve(BOOKINGS_FILE), bookingLines);

        List<String> waitlistLines = new ArrayList<>();
        waitlistLines.add(CsvUtils.joinRow("entryId", "sessionId", "customerName", "seatCount", "requestedAt"));
        waitlist.stream()
                .map(w -> CsvUtils.joinRow(
                        w.entryId(),
                        w.sessionId(),
                        w.customerName(),
                        String.valueOf(w.seatCount()),
                        w.requestedAt().toString()
                ))
                .forEach(waitlistLines::add);
        CsvUtils.atomicWrite(dataDir.resolve(WAITLIST_FILE), waitlistLines);
    }
}
