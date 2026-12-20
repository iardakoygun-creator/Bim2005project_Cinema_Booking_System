package com.cinema.cli;

import com.cinema.annotation.Command;
import com.cinema.model.Booking;
import com.cinema.model.Movie;
import com.cinema.model.Seat;
import com.cinema.model.Session;
import com.cinema.model.WaitlistEntry;
import com.cinema.service.CinemaManager;
import com.cinema.service.ReportService;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Terminal commands registered automatically via the custom {@link Command} runtime annotation.
 */
public class CinemaCommands {
    private final CinemaManager manager;
    private final ReportService reports;
    private final CommandRegistry registry;
    private volatile boolean exitRequested;

    public CinemaCommands(CinemaManager manager, ReportService reports, CommandRegistry registry) {
        this.manager = manager;
        this.reports = reports;
        this.registry = registry;
    }

    public boolean isExitRequested() {
        return exitRequested;
    }

    // -------------------- General --------------------

    @Command(name = "help", usage = "help", description = "Show all available commands.")
    public void help(Map<String, String> flags) {
        System.out.println("=== Available Commands ===");
        for (CommandRegistry.RegisteredCommand cmd : registry.listCommands()) {
            String display = cmd.usage().isEmpty() ? cmd.name() : cmd.usage();
            System.out.printf(Locale.ENGLISH, "  %-66s %s%n", display, cmd.description());
        }
    }

    @Command(name = "save", usage = "save", description = "Save all records immediately to storage.")
    public void save(Map<String, String> flags) {
        try {
            manager.saveNow();
            System.out.println("Data saved successfully.");
        } catch (IOException e) {
            throw new IllegalStateException("Failed to save data: " + e.getMessage(), e);
        }
    }

    @Command(name = "exit", usage = "exit", description = "Save data and exit the program.")
    public void exit(Map<String, String> flags) {
        exitRequested = true;
    }

    @Command(name = "quit", usage = "quit", description = "Alias for exit.")
    public void quit(Map<String, String> flags) {
        exitRequested = true;
    }

    // -------------------- Movie CRUD --------------------

    @Command(name = "movie add",
            usage = "movie add --id M4 --title \"Inception\" --genre \"Sci-Fi\" --duration 148",
            description = "Add a new movie.")
    public void movieAdd(Map<String, String> flags) {
        String id = requireFlag(flags, "id");
        String title = requireFlag(flags, "title");
        String genre = requireFlag(flags, "genre");
        int duration = requireIntFlag(flags, "duration");
        Movie movie = manager.addMovie(id, title, genre, duration);
        persistIfAuto();
        System.out.println("Movie added: " + movie);
    }

    @Command(name = "movie list",
            usage = "movie list [--genre Sci-Fi] [--title Dune] [--min-duration N] [--max-duration N] [--sort title|duration]",
            description = "List or filter/sort movies.")
    public void movieList(Map<String, String> flags) {
        List<Movie> movies = manager.searchMovies(
                flags.get("genre"),
                flags.get("title"),
                optionalIntFlag(flags, "min-duration"),
                optionalIntFlag(flags, "max-duration"),
                flags.get("sort")
        );
        if (movies.isEmpty()) {
            System.out.println("No movies found.");
            return;
        }
        System.out.println("=== Movies (" + movies.size() + ") ===");
        movies.forEach(System.out::println);
    }

    @Command(name = "movie find",
            usage = "movie find --id M1",
            description = "Find a movie by ID.")
    public void movieFind(Map<String, String> flags) {
        String id = requireFlag(flags, "id");
        Movie movie = manager.findMovieById(id)
                .orElseThrow(() -> new IllegalArgumentException("Movie not found: " + id));
        System.out.println(movie);
    }

    @Command(name = "movie update",
            usage = "movie update --id M1 [--title ...] [--genre ...] [--duration N]",
            description = "Update an existing movie.")
    public void movieUpdate(Map<String, String> flags) {
        String id = requireFlag(flags, "id");
        Movie updated = manager.updateMovie(
                id,
                flags.get("title"),
                flags.get("genre"),
                optionalIntFlag(flags, "duration")
        );
        persistIfAuto();
        System.out.println("Movie updated: " + updated);
    }

    @Command(name = "movie delete",
            usage = "movie delete --id M4",
            description = "Delete a movie not referenced by any session.")
    public void movieDelete(Map<String, String> flags) {
        String id = requireFlag(flags, "id");
        boolean removed = manager.removeMovie(id);
        if (!removed) {
            throw new IllegalArgumentException("Movie not found: " + id);
        }
        persistIfAuto();
        System.out.println("Movie " + id.toUpperCase(Locale.ENGLISH) + " deleted.");
    }

    // -------------------- Session CRUD --------------------

    @Command(name = "session add",
            usage = "session add --id S5 --movie M1 --hall \"Hall 3\" --time \"2027-01-10 20:00\" --rows 4 --cols 6 [--price 180]",
            description = "Schedule a new screening session.")
    public void sessionAdd(Map<String, String> flags) {
        String id = requireFlag(flags, "id");
        String movieId = requireFlag(flags, "movie");
        String hall = requireFlag(flags, "hall");
        String time = requireFlag(flags, "time");
        int rows = requireIntFlag(flags, "rows");
        int cols = requireIntFlag(flags, "cols");
        double price = flags.containsKey("price") ? parseDouble(flags.get("price"), "price") : manager.getDefaultTicketPrice();

        Movie movie = manager.findMovieById(movieId)
                .orElseThrow(() -> new IllegalArgumentException("Movie not found: " + movieId));
        Session created = manager.addSession(id, movie, hall, time, rows, cols, price);
        persistIfAuto();
        System.out.println("Session created: " + created);
    }

    @Command(name = "session list",
            usage = "session list [--movie M1] [--hall \"Hall 1\"] [--date 2026-12-21] [--min-available N] [--sort time|available]",
            description = "List or filter/sort scheduled sessions.")
    public void sessionList(Map<String, String> flags) {
        List<Session> sessions = manager.searchSessions(
                flags.get("movie"),
                flags.get("hall"),
                flags.get("date"),
                optionalIntFlag(flags, "min-available"),
                flags.get("sort")
        );
        if (sessions.isEmpty()) {
            System.out.println("No sessions found.");
            return;
        }
        System.out.println("=== Sessions (" + sessions.size() + ") ===");
        sessions.forEach(System.out::println);
    }

    @Command(name = "session find",
            usage = "session find --id S1",
            description = "Show session details and seat map.")
    public void sessionFind(Map<String, String> flags) {
        String id = requireFlag(flags, "id");
        Session session = manager.findSessionById(id)
                .orElseThrow(() -> new IllegalArgumentException("Session not found: " + id));
        System.out.println(session);
        System.out.println(session.getSeatMap());
    }

    @Command(name = "session update",
            usage = "session update --id S1 [--hall \"Hall 2\"] [--time \"2027-01-12 19:00\"] [--price 200]",
            description = "Update a session's hall, date/time, or price.")
    public void sessionUpdate(Map<String, String> flags) {
        String id = requireFlag(flags, "id");
        Double price = flags.containsKey("price") ? parseDouble(flags.get("price"), "price") : null;
        Session updated = manager.updateSession(id, flags.get("hall"), flags.get("time"), price);
        persistIfAuto();
        System.out.println("Session updated: " + updated);
    }

    @Command(name = "session delete",
            usage = "session delete --id S4",
            description = "Delete a session with no active bookings.")
    public void sessionDelete(Map<String, String> flags) {
        String id = requireFlag(flags, "id");
        boolean removed = manager.removeSession(id);
        if (!removed) {
            throw new IllegalArgumentException("Session not found: " + id);
        }
        persistIfAuto();
        System.out.println("Session " + id.toUpperCase(Locale.ENGLISH) + " deleted.");
    }

    // -------------------- Seats --------------------

    @Command(name = "seat map",
            usage = "seat map --session S1",
            description = "Print the seat availability grid for a session.")
    public void seatMap(Map<String, String> flags) {
        String sessionId = requireFlag(flags, "session");
        Session session = manager.findSessionById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("Session not found: " + sessionId));
        System.out.println(session.getSeatMap());
    }

    @Command(name = "seat block",
            usage = "seat block --session S1 --seats A1,A2",
            description = "Block available seat(s) for maintenance.")
    public void seatBlock(Map<String, String> flags) {
        String sessionId = requireFlag(flags, "session");
        List<String> seats = parseSeatList(requireFlag(flags, "seats"));
        List<Seat> updated = manager.updateSeatsAvailability(sessionId, seats, true);
        persistIfAuto();
        System.out.println("Blocked seat(s): " + formatSeatList(updated));
    }

    @Command(name = "seat unblock",
            usage = "seat unblock --session S1 --seats A1,A2",
            description = "Unblock maintenance seat(s) back to AVAILABLE.")
    public void seatUnblock(Map<String, String> flags) {
        String sessionId = requireFlag(flags, "session");
        List<String> seats = parseSeatList(requireFlag(flags, "seats"));
        List<Seat> updated = manager.updateSeatsAvailability(sessionId, seats, false);
        persistIfAuto();
        System.out.println("Unblocked seat(s): " + formatSeatList(updated));
    }

    // -------------------- Bookings --------------------

    @Command(name = "booking reserve",
            usage = "booking reserve --session S1 --customer \"Ali Kaya\" --seats A1,A2",
            description = "Reserve one or more seats atomically.")
    public void bookingReserve(Map<String, String> flags) {
        String sessionId = requireFlag(flags, "session");
        String customer = requireFlag(flags, "customer");
        List<String> seats = parseSeatList(requireFlag(flags, "seats"));
        Booking booking = manager.reserveSeats(customer, sessionId, seats);
        persistIfAuto();
        System.out.println("Reservation confirmed!");
        System.out.println(booking.getBookingSummary());
    }

    @Command(name = "booking list",
            usage = "booking list [--customer Eren] [--session S1] [--status active|cancelled]",
            description = "List or filter bookings.")
    public void bookingList(Map<String, String> flags) {
        Boolean activeFilter = null;
        if (flags.containsKey("status")) {
            String s = flags.get("status").trim().toLowerCase(Locale.ENGLISH);
            if ("active".equals(s)) {
                activeFilter = true;
            } else if ("cancelled".equals(s) || "canceled".equals(s)) {
                activeFilter = false;
            } else {
                throw new IllegalArgumentException("Invalid status '" + s + "'. Use 'active' or 'cancelled'.");
            }
        }
        List<Booking> bookings = manager.searchBookings(flags.get("customer"), flags.get("session"), activeFilter);
        if (bookings.isEmpty()) {
            System.out.println("No bookings found.");
            return;
        }
        System.out.println("=== Bookings (" + bookings.size() + ") ===");
        bookings.forEach(System.out::println);
    }

    @Command(name = "booking find",
            usage = "booking find --id BK-101",
            description = "Inspect booking details by ID.")
    public void bookingFind(Map<String, String> flags) {
        String id = requireFlag(flags, "id");
        Booking booking = manager.findBookingById(id)
                .orElseThrow(() -> new IllegalArgumentException("Booking not found: " + id));
        System.out.println(booking.getBookingSummary());
    }

    @Command(name = "booking cancel",
            usage = "booking cancel --id BK-101",
            description = "Cancel an active booking and release its seats.")
    public void bookingCancel(Map<String, String> flags) {
        String id = requireFlag(flags, "id");
        Booking booking = manager.findBookingById(id)
                .orElseThrow(() -> new IllegalArgumentException("Booking not found: " + id));
        if (!booking.isActive()) {
            throw new IllegalStateException("Booking " + booking.getBookingId() + " is already cancelled.");
        }
        String sessionId = booking.getSession().getSessionId();
        boolean cancelled = manager.cancelBooking(booking.getBookingId());
        if (!cancelled) {
            throw new IllegalStateException("Could not cancel booking " + booking.getBookingId() + ".");
        }
        persistIfAuto();
        System.out.println("Booking " + booking.getBookingId() + " cancelled. Reserved seats returned to AVAILABLE.");

        Optional<WaitlistEntry> nextWaiting = manager.findNextMatchingWaitlist(sessionId);
        nextWaiting.ifPresent(entry -> System.out.println(
                "Waitlist notice: " + entry.customerName() + " (" + entry.entryId()
                        + ") is waiting for " + entry.seatCount() + " seat(s) in " + sessionId + "."));
    }

    // -------------------- Waitlist --------------------

    @Command(name = "waitlist add",
            usage = "waitlist add --session S1 --customer \"Ayse Demir\" --seats 2",
            description = "Add a customer to the FIFO waitlist for a session.")
    public void waitlistAdd(Map<String, String> flags) {
        String sessionId = requireFlag(flags, "session");
        String customer = requireFlag(flags, "customer");
        int seats = requireIntFlag(flags, "seats");
        WaitlistEntry entry = manager.addToWaitlist(sessionId, customer, seats);
        persistIfAuto();
        System.out.println("Added to waitlist: " + entry);
    }

    @Command(name = "waitlist list",
            usage = "waitlist list",
            description = "Show all customers waiting in FIFO order.")
    public void waitlistList(Map<String, String> flags) {
        List<WaitlistEntry> entries = manager.getWaitlist();
        if (entries.isEmpty()) {
            System.out.println("Waitlist is empty.");
            return;
        }
        System.out.println("=== Waitlist (" + entries.size() + ") ===");
        entries.forEach(System.out::println);
    }

    // -------------------- Reports --------------------

    @Command(name = "report occupancy",
            usage = "report occupancy",
            description = "Show seat occupancy rate for every session (Streams).")
    public void reportOccupancy(Map<String, String> flags) {
        System.out.println(reports.formatOccupancyReport());
    }

    @Command(name = "report popular-movies",
            usage = "report popular-movies",
            description = "Rank movies by active seats sold and revenue (Streams).")
    public void reportPopularMovies(Map<String, String> flags) {
        System.out.println(reports.formatPopularMoviesReport());
    }

    @Command(name = "report revenue",
            usage = "report revenue",
            description = "Summarize active/cancelled bookings and revenue per hall (Streams).")
    public void reportRevenue(Map<String, String> flags) {
        System.out.println(reports.formatRevenueReport());
    }

    @Command(name = "report customer-activity",
            usage = "report customer-activity",
            description = "Summarize bookings, seats, and spend per customer (Streams).")
    public void reportCustomerActivity(Map<String, String> flags) {
        System.out.println(reports.formatCustomerActivityReport());
    }

    @Command(name = "report export",
            usage = "report export --report occupancy --out ./occupancy.csv",
            description = "Export a report as CSV using atomic file write.")
    public void reportExport(Map<String, String> flags) {
        String reportName = requireFlag(flags, "report");
        String out = requireFlag(flags, "out");
        try {
            Path exported = reports.exportReportCsv(reportName, Path.of(out));
            System.out.println("Exported '" + reportName + "' report to " + exported.toAbsolutePath().normalize());
        } catch (IOException e) {
            throw new IllegalStateException("Failed to export report: " + e.getMessage(), e);
        }
    }

    // -------------------- Helpers --------------------

    private void persistIfAuto() {
        // In DB mode, changes are already committed per transaction; in file mode, auto-save + exit save persist cleanly.
        if (manager.getStorage().modeName().startsWith("db")) {
            return;
        }
        try {
            manager.saveNow();
        } catch (IOException e) {
            System.err.println("Warning: immediate save failed (" + e.getMessage() + "). Will retry on auto-save/exit.");
        }
    }

    private static String requireFlag(Map<String, String> flags, String key) {
        String value = flags.get(key);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing required option '--" + key + "'.");
        }
        return value.trim();
    }

    private static int requireIntFlag(Map<String, String> flags, String key) {
        String raw = requireFlag(flags, key);
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Option '--" + key + "' must be a valid integer, got '" + raw + "'.");
        }
    }

    private static Integer optionalIntFlag(Map<String, String> flags, String key) {
        if (!flags.containsKey(key)) {
            return null;
        }
        String raw = flags.get(key).trim();
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Option '--" + key + "' must be a valid integer, got '" + raw + "'.");
        }
    }

    private static double parseDouble(String raw, String key) {
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Option '--" + key + "' must be a valid number, got '" + raw + "'.");
        }
    }

    private static List<String> parseSeatList(String raw) {
        List<String> seats = Arrays.stream(raw.split("[,\\s]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.toUpperCase(Locale.ENGLISH))
                .toList();
        if (seats.isEmpty()) {
            throw new IllegalArgumentException("Please specify at least one seat code (e.g., A1,A2).");
        }
        return seats;
    }

    private static String formatSeatList(List<Seat> seats) {
        return seats.stream().map(Seat::getSeatNumber).collect(Collectors.joining(", "));
    }
}
