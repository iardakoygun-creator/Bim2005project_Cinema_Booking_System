package com.cinema.cli;

import com.cinema.model.Booking;
import com.cinema.model.Movie;
import com.cinema.model.Seat;
import com.cinema.model.Session;
import com.cinema.model.WaitlistEntry;
import com.cinema.service.AutoSaveService;
import com.cinema.service.CinemaManager;
import com.cinema.service.ReportService;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Human-friendly, guided terminal menu built on top of the existing
 * {@link CinemaManager}, {@link ReportService}, and {@link CommandRegistry}.
 * Option 4 also opens the classic {@code cinema>} command prompt.
 */
public class InteractiveMenuUI {
    private final CinemaManager manager;
    private final ReportService reports;
    private final CommandRegistry registry;
    private final CinemaCommands commands;
    private final AutoSaveService autoSave;
    private final BufferedReader reader;

    public InteractiveMenuUI(CinemaManager manager,
                             ReportService reports,
                             CommandRegistry registry,
                             CinemaCommands commands,
                             AutoSaveService autoSave,
                             BufferedReader reader) {
        this.manager = manager;
        this.reports = reports;
        this.registry = registry;
        this.commands = commands;
        this.autoSave = autoSave;
        this.reader = reader;
    }

    public void start() throws IOException {
        boolean running = true;
        while (running && !commands.isExitRequested()) {
            long activeBookings = manager.getAllBookings().stream().filter(Booking::isActive).count();
            String storageLabel = manager.getStorage().modeName().startsWith("db") ? "H2 Database" : "CSV Files";

            System.out.println();
            System.out.println("==============================================");
            System.out.println("        CINEMA TICKET BOOKING SYSTEM          ");
            System.out.println("                 v" + AppConfig.VERSION);
            System.out.println("==============================================");
            System.out.printf(Locale.ENGLISH, "  Storage   : %s  |  Auto-save: %ds%n", storageLabel, autoSave.getIntervalSeconds());
            System.out.printf(Locale.ENGLISH, "  Overview  : %d movie(s) | %d session(s) | %d active booking(s)%n",
                    manager.getAllMovies().size(), manager.getAllSessions().size(), activeBookings);
            System.out.println("----------------------------------------------");
            System.out.println("  1) Customer Menu  (browse, reserve, cancel)");
            System.out.println("  2) Staff Menu     (manage movies, sessions, seats)");
            System.out.println("  3) Reports        (stats & CSV export)");
            System.out.println("  4) Command Mode   (type commands like 'help')");
            System.out.println("  0) Save & Exit");
            System.out.println("----------------------------------------------");

            String choice = prompt("Your choice: ");
            if (choice == null) {
                break;
            }
            switch (choice) {
                case "1" -> showCustomerMenu();
                case "2" -> showStaffMenu();
                case "3" -> showReportsMenu();
                case "4" -> runCommandMode();
                case "0" -> running = false;
                default -> System.err.println("Please enter a number from 0 to 4.");
            }
        }
    }

    // -------------------- Customer Menu --------------------

    private void showCustomerMenu() throws IOException {
        while (true) {
            System.out.println();
            System.out.println("--- Customer Menu ---");
            System.out.println("  1) Browse Movies & Sessions");
            System.out.println("  2) Search Movies");
            System.out.println("  3) Search Sessions");
            System.out.println("  4) Reserve Seats");
            System.out.println("  5) View Booking Details");
            System.out.println("  6) Cancel a Booking");
            System.out.println("  7) Join Waitlist");
            System.out.println("  0) Back");

            String choice = prompt("Your choice: ");
            if (choice == null || "0".equals(choice)) {
                return;
            }
            switch (choice) {
                case "1" -> browseMoviesAndSessions();
                case "2" -> searchMovies();
                case "3" -> searchSessions();
                case "4" -> reserveSeats();
                case "5" -> viewBookingDetails();
                case "6" -> cancelBooking();
                case "7" -> joinWaitlist();
                default -> System.err.println("Please enter a number from 0 to 7.");
            }
        }
    }

    private void browseMoviesAndSessions() throws IOException {
        printMovies(manager.getAllMovies());
        List<Session> sessions = manager.getAllSessions();
        printSessions(sessions);
        if (sessions.isEmpty()) {
            return;
        }

        while (true) {
            String id = prompt("\nEnter a Session ID to see its seat map (Enter or 0 to go back): ");
            if (id == null || id.isEmpty() || "0".equals(id)) {
                return;
            }
            Optional<Session> session = manager.findSessionById(id);
            if (session.isEmpty()) {
                System.err.println("Session not found: " + id);
            } else {
                System.out.println();
                System.out.println(session.get().getSeatMap());
            }
        }
    }

    private void searchMovies() throws IOException {
        System.out.println();
        System.out.println("--- Search Movies (press Enter to skip any filter) ---");
        String genre = promptOptional("Genre (e.g. Sci-Fi): ");
        String title = promptOptional("Title contains: ");
        Integer minDur = promptOptionalInt("Minimum duration (min): ");
        if (minDur != null && minDur < 0) {
            System.err.println("Duration cannot be negative.");
            return;
        }
        Integer maxDur = promptOptionalInt("Maximum duration (min): ");
        String sort = promptOptional("Sort by (title / duration): ");

        printMovies(manager.searchMovies(genre, title, minDur, maxDur, sort));
    }

    private void searchSessions() throws IOException {
        System.out.println();
        System.out.println("--- Search Sessions (press Enter to skip any filter) ---");
        String movie = promptOptional("Movie ID or title: ");
        String hall = promptOptional("Hall (e.g. Hall 1): ");
        String date = promptOptional("Date (YYYY-MM-DD): ");
        Integer minAvail = promptOptionalInt("Minimum available seats: ");
        String sort = promptOptional("Sort by (time / available): ");

        printSessions(manager.searchSessions(movie, hall, date, minAvail, sort));
    }

    private void reserveSeats() throws IOException {
        List<Session> sessions = manager.getAllSessions();
        if (sessions.isEmpty()) {
            System.out.println("There are no scheduled sessions yet.");
            return;
        }
        printSessions(sessions);

        String sessionId = prompt("Choose Session ID (0 to cancel): ");
        if (isCancelled(sessionId)) {
            return;
        }
        Optional<Session> sessionOpt = manager.findSessionById(sessionId);
        if (sessionOpt.isEmpty()) {
            System.err.println("No session found with ID '" + sessionId + "'.");
            return;
        }
        Session session = sessionOpt.get();
        System.out.println();
        System.out.println(session.getSeatMap());

        if (session.getAvailableSeats().isEmpty()) {
            System.out.println("\nThis session is currently full. You can join the waitlist from the Customer Menu.");
            return;
        }

        String customer = prompt("\nYour name (0 to cancel): ");
        if (isCancelled(customer)) {
            return;
        }
        if (customer.isEmpty()) {
            System.err.println("Customer name cannot be empty.");
            return;
        }

        String seatsInput = prompt("Seat(s) to reserve, e.g. A1, A2 (0 to cancel): ");
        if (isCancelled(seatsInput)) {
            return;
        }
        List<String> seats = parseSeatList(seatsInput);
        if (seats.isEmpty()) {
            System.err.println("Please enter at least one seat code.");
            return;
        }

        try {
            Booking booking = manager.reserveSeats(customer, session.getSessionId(), seats);
            persistIfFileMode();
            System.out.println();
            System.out.println("Great! Your reservation is confirmed:");
            System.out.println(booking.getBookingSummary());
        } catch (IllegalArgumentException | IllegalStateException e) {
            System.err.println("Could not complete reservation: " + e.getMessage());
        }
    }

    private void viewBookingDetails() throws IOException {
        String id = prompt("Enter Booking ID, e.g. BK-101 (0 to cancel): ");
        if (isCancelled(id) || id.isEmpty()) {
            return;
        }
        Optional<Booking> booking = manager.findBookingById(id);
        if (booking.isEmpty()) {
            System.err.println("No booking found with ID '" + id + "'.");
            return;
        }
        System.out.println();
        System.out.println(booking.get().getBookingSummary());
    }

    private void cancelBooking() throws IOException {
        List<Booking> active = manager.searchBookings(null, null, true);
        if (active.isEmpty()) {
            System.out.println("There are no active bookings to cancel.");
            return;
        }
        System.out.println();
        System.out.println("=== Active Bookings ===");
        active.forEach(System.out::println);

        String id = prompt("Booking ID to cancel (0 to go back): ");
        if (isCancelled(id) || id.isEmpty()) {
            return;
        }
        Optional<Booking> bookingOpt = manager.findBookingById(id);
        if (bookingOpt.isEmpty()) {
            System.err.println("No booking found with ID '" + id + "'.");
            return;
        }
        Booking booking = bookingOpt.get();
        if (!booking.isActive()) {
            System.out.println("Booking " + booking.getBookingId() + " is already cancelled.");
            return;
        }

        String confirm = prompt("Cancel " + booking.getBookingId() + " for " + booking.getCustomerName() + "? (y/n): ");
        if (confirm == null || !confirm.equalsIgnoreCase("y")) {
            System.out.println("Cancellation aborted.");
            return;
        }

        String sessionId = booking.getSession().getSessionId();
        if (manager.cancelBooking(booking.getBookingId())) {
            persistIfFileMode();
            System.out.println("Booking " + booking.getBookingId() + " has been cancelled and seats are available again.");
            manager.findNextMatchingWaitlist(sessionId).ifPresent(entry -> System.out.println(
                    "Waitlist notice: " + entry.customerName() + " (" + entry.entryId()
                            + ") is waiting for " + entry.seatCount() + " seat(s) in " + sessionId + "."));
        } else {
            System.err.println("Could not cancel booking " + booking.getBookingId() + ".");
        }
    }

    private void joinWaitlist() throws IOException {
        List<Session> sessions = manager.getAllSessions();
        if (sessions.isEmpty()) {
            System.out.println("There are no scheduled sessions yet.");
            return;
        }
        printSessions(sessions);

        String sessionId = prompt("Session ID (0 to cancel): ");
        if (isCancelled(sessionId)) {
            return;
        }
        String customer = prompt("Your name (0 to cancel): ");
        if (isCancelled(customer)) {
            return;
        }
        Integer seatCount = promptRequiredInt("How many seats do you need? (1-10): ");
        if (seatCount == null) {
            return;
        }

        try {
            WaitlistEntry entry = manager.addToWaitlist(sessionId, customer, seatCount);
            persistIfFileMode();
            System.out.println("You're on the waitlist: " + entry);
        } catch (IllegalArgumentException e) {
            System.err.println("Could not add to waitlist: " + e.getMessage());
        }
    }

    // -------------------- Staff Menu --------------------

    private void showStaffMenu() throws IOException {
        while (true) {
            System.out.println();
            System.out.println("--- Staff Menu ---");
            System.out.println("  1) Add Movie");
            System.out.println("  2) Update Movie");
            System.out.println("  3) Delete Movie");
            System.out.println("  4) Add Session");
            System.out.println("  5) Update Session");
            System.out.println("  6) Delete Session");
            System.out.println("  7) Block / Unblock Seat(s)");
            System.out.println("  8) View / Filter All Bookings");
            System.out.println("  9) View Waitlist");
            System.out.println("  0) Back");

            String choice = prompt("Your choice: ");
            if (choice == null || "0".equals(choice)) {
                return;
            }
            switch (choice) {
                case "1" -> addMovie();
                case "2" -> updateMovie();
                case "3" -> deleteMovie();
                case "4" -> addSession();
                case "5" -> updateSession();
                case "6" -> deleteSession();
                case "7" -> manageSeats();
                case "8" -> viewAllBookings();
                case "9" -> viewWaitlist();
                default -> System.err.println("Please enter a number from 0 to 9.");
            }
        }
    }

    private void addMovie() throws IOException {
        printMovies(manager.getAllMovies());
        String id = prompt("New Movie ID, e.g. M4 (0 to cancel): ");
        if (isCancelled(id)) {
            return;
        }
        String title = prompt("Movie Title (0 to cancel): ");
        if (isCancelled(title)) {
            return;
        }
        String genre = prompt("Genre, e.g. Sci-Fi (0 to cancel): ");
        if (isCancelled(genre)) {
            return;
        }
        Integer duration = promptRequiredInt("Duration in minutes (1-600): ");
        if (duration == null) {
            return;
        }

        try {
            Movie movie = manager.addMovie(id, title, genre, duration);
            persistIfFileMode();
            System.out.println("Movie added: " + movie);
        } catch (IllegalArgumentException e) {
            System.err.println("Could not add movie: " + e.getMessage());
        }
    }

    private void updateMovie() throws IOException {
        List<Movie> movies = manager.getAllMovies();
        if (movies.isEmpty()) {
            System.out.println("No movies available to update.");
            return;
        }
        printMovies(movies);
        String id = prompt("Movie ID to update (0 to cancel): ");
        if (isCancelled(id)) {
            return;
        }
        Optional<Movie> existingOpt = manager.findMovieById(id);
        if (existingOpt.isEmpty()) {
            System.err.println("Movie not found: " + id);
            return;
        }
        Movie existing = existingOpt.get();
        System.out.println("Editing " + existing + " (press Enter to keep current value)");
        String title = promptOptional("New title [" + existing.title() + "]: ");
        String genre = promptOptional("New genre [" + existing.genre() + "]: ");
        Integer duration = promptOptionalInt("New duration [" + existing.durationMinutes() + "]: ");

        try {
            Movie updated = manager.updateMovie(existing.movieId(), title, genre, duration);
            persistIfFileMode();
            System.out.println("Movie updated: " + updated);
        } catch (IllegalArgumentException | IllegalStateException e) {
            System.err.println("Could not update movie: " + e.getMessage());
        }
    }

    private void deleteMovie() throws IOException {
        List<Movie> movies = manager.getAllMovies();
        if (movies.isEmpty()) {
            System.out.println("No movies available to delete.");
            return;
        }
        printMovies(movies);
        String id = prompt("Movie ID to delete (0 to cancel): ");
        if (isCancelled(id)) {
            return;
        }
        try {
            if (manager.removeMovie(id)) {
                persistIfFileMode();
                System.out.println("Movie " + id.toUpperCase(Locale.ENGLISH) + " deleted.");
            } else {
                System.err.println("Movie not found: " + id);
            }
        } catch (IllegalStateException e) {
            System.err.println("Could not delete movie: " + e.getMessage());
        }
    }

    private void addSession() throws IOException {
        List<Movie> movies = manager.getAllMovies();
        if (movies.isEmpty()) {
            System.out.println("Please add a movie first.");
            return;
        }
        printMovies(movies);
        String movieId = prompt("Select Movie ID (0 to cancel): ");
        if (isCancelled(movieId)) {
            return;
        }
        Optional<Movie> movieOpt = manager.findMovieById(movieId);
        if (movieOpt.isEmpty()) {
            System.err.println("Movie not found: " + movieId);
            return;
        }

        printSessions(manager.getAllSessions());
        String sessionId = prompt("New Session ID, e.g. S5 (0 to cancel): ");
        if (isCancelled(sessionId)) {
            return;
        }
        String hall = prompt("Hall name, e.g. Hall 3 (0 to cancel): ");
        if (isCancelled(hall)) {
            return;
        }
        String exampleTime = LocalDate.now().plusDays(3) + " 20:00";
        String dateTime = prompt("Date & time (YYYY-MM-DD HH:MM, e.g. " + exampleTime + "): ");
        if (isCancelled(dateTime)) {
            return;
        }
        Integer rows = promptRequiredInt("Number of rows (1-26): ");
        if (rows == null) {
            return;
        }
        Integer cols = promptRequiredInt("Seats per row (1-26): ");
        if (cols == null) {
            return;
        }
        Double price = promptOptionalDouble(
                String.format(Locale.ENGLISH, "Ticket price [Enter for %.2f]: ", manager.getDefaultTicketPrice()));
        double finalPrice = price == null ? manager.getDefaultTicketPrice() : price;

        try {
            Session created = manager.addSession(sessionId, movieOpt.get(), hall, dateTime, rows, cols, finalPrice);
            persistIfFileMode();
            System.out.println("Session created: " + created);
        } catch (IllegalArgumentException | IllegalStateException e) {
            System.err.println("Could not create session: " + e.getMessage());
        }
    }

    private void updateSession() throws IOException {
        List<Session> sessions = manager.getAllSessions();
        if (sessions.isEmpty()) {
            System.out.println("No sessions available to update.");
            return;
        }
        printSessions(sessions);
        String id = prompt("Session ID to update (0 to cancel): ");
        if (isCancelled(id)) {
            return;
        }
        Optional<Session> existingOpt = manager.findSessionById(id);
        if (existingOpt.isEmpty()) {
            System.err.println("Session not found: " + id);
            return;
        }
        Session existing = existingOpt.get();
        System.out.println("Editing " + existing.getSessionId() + " (press Enter to keep current value)");
        String hall = promptOptional("New hall [" + existing.getHallName() + "]: ");
        String time = promptOptional("New date/time YYYY-MM-DD HH:MM [" + existing.getDateTime() + "]: ");
        Double price = promptOptionalDouble(
                String.format(Locale.ENGLISH, "New price [%.2f]: ", existing.getTicketPrice()));

        try {
            Session updated = manager.updateSession(existing.getSessionId(), hall, time, price);
            persistIfFileMode();
            System.out.println("Session updated: " + updated);
        } catch (IllegalArgumentException | IllegalStateException e) {
            System.err.println("Could not update session: " + e.getMessage());
        }
    }

    private void deleteSession() throws IOException {
        List<Session> sessions = manager.getAllSessions();
        if (sessions.isEmpty()) {
            System.out.println("No sessions available to delete.");
            return;
        }
        printSessions(sessions);
        String id = prompt("Session ID to delete (0 to cancel): ");
        if (isCancelled(id)) {
            return;
        }
        try {
            if (manager.removeSession(id)) {
                persistIfFileMode();
                System.out.println("Session " + id.toUpperCase(Locale.ENGLISH) + " deleted.");
            } else {
                System.err.println("Session not found: " + id);
            }
        } catch (IllegalStateException e) {
            System.err.println("Could not delete session: " + e.getMessage());
        }
    }

    private void manageSeats() throws IOException {
        List<Session> sessions = manager.getAllSessions();
        if (sessions.isEmpty()) {
            System.out.println("No sessions available.");
            return;
        }
        printSessions(sessions);
        String sessionId = prompt("Session ID (0 to cancel): ");
        if (isCancelled(sessionId)) {
            return;
        }
        Optional<Session> sessionOpt = manager.findSessionById(sessionId);
        if (sessionOpt.isEmpty()) {
            System.err.println("Session not found: " + sessionId);
            return;
        }
        Session session = sessionOpt.get();
        System.out.println();
        System.out.println(session.getSeatMap());

        System.out.println("\n  1) Block seat(s) for maintenance");
        System.out.println("  2) Unblock seat(s)");
        System.out.println("  0) Back");
        String action = prompt("Your choice: ");
        if (action == null || "0".equals(action)) {
            return;
        }
        boolean block;
        if ("1".equals(action)) {
            block = true;
        } else if ("2".equals(action)) {
            block = false;
        } else {
            System.err.println("Invalid option.");
            return;
        }

        String seatsInput = prompt("Seat(s), e.g. A1, A2 (0 to cancel): ");
        if (isCancelled(seatsInput)) {
            return;
        }
        List<String> seats = parseSeatList(seatsInput);
        if (seats.isEmpty()) {
            System.err.println("Please enter at least one seat code.");
            return;
        }

        try {
            List<Seat> updated = manager.updateSeatsAvailability(session.getSessionId(), seats, block);
            persistIfFileMode();
            String labels = updated.stream().map(Seat::getSeatNumber).collect(Collectors.joining(", "));
            System.out.println((block ? "Blocked" : "Unblocked") + " seat(s): " + labels);
            System.out.println();
            manager.findSessionById(session.getSessionId()).ifPresent(s -> System.out.println(s.getSeatMap()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            System.err.println("Seat update failed: " + e.getMessage());
        }
    }

    private void viewAllBookings() throws IOException {
        System.out.println();
        System.out.println("--- View Bookings (press Enter to skip any filter) ---");
        String customer = promptOptional("Customer contains: ");
        String session = promptOptional("Session ID: ");
        String statusInput = promptOptional("Status (active / cancelled): ");
        Boolean activeFilter = null;
        if (statusInput != null) {
            if ("active".equalsIgnoreCase(statusInput)) {
                activeFilter = true;
            } else if ("cancelled".equalsIgnoreCase(statusInput) || "canceled".equalsIgnoreCase(statusInput)) {
                activeFilter = false;
            } else {
                System.err.println("Invalid status '" + statusInput + "'. Use 'active' or 'cancelled'.");
                return;
            }
        }

        List<Booking> bookings = manager.searchBookings(customer, session, activeFilter);
        if (bookings.isEmpty()) {
            System.out.println("No matching bookings found.");
            return;
        }
        System.out.println();
        System.out.println("=== Bookings (" + bookings.size() + ") ===");
        bookings.forEach(System.out::println);
    }

    private void viewWaitlist() {
        List<WaitlistEntry> entries = manager.getWaitlist();
        System.out.println();
        if (entries.isEmpty()) {
            System.out.println("Waitlist is currently empty.");
            return;
        }
        System.out.println("=== Waitlist (" + entries.size() + ") ===");
        entries.forEach(System.out::println);
    }

    // -------------------- Reports Menu --------------------

    private void showReportsMenu() throws IOException {
        while (true) {
            System.out.println();
            System.out.println("--- Reports ---");
            System.out.println("  1) Session Occupancy");
            System.out.println("  2) Popular Movies");
            System.out.println("  3) Revenue by Hall");
            System.out.println("  4) Customer Activity");
            System.out.println("  5) Export Report to CSV");
            System.out.println("  0) Back");

            String choice = prompt("Your choice: ");
            if (choice == null || "0".equals(choice)) {
                return;
            }
            System.out.println();
            switch (choice) {
                case "1" -> System.out.println(reports.formatOccupancyReport());
                case "2" -> System.out.println(reports.formatPopularMoviesReport());
                case "3" -> System.out.println(reports.formatRevenueReport());
                case "4" -> System.out.println(reports.formatCustomerActivityReport());
                case "5" -> exportReport();
                default -> System.err.println("Please enter a number from 0 to 5.");
            }
        }
    }

    private void exportReport() throws IOException {
        System.out.println("Choose a report to export:");
        System.out.println("  1) occupancy");
        System.out.println("  2) popular-movies");
        System.out.println("  3) revenue");
        System.out.println("  4) customer-activity");
        String choice = prompt("Report number (0 to cancel): ");
        if (isCancelled(choice)) {
            return;
        }
        String reportName = switch (choice) {
            case "1" -> "occupancy";
            case "2" -> "popular-movies";
            case "3" -> "revenue";
            case "4" -> "customer-activity";
            default -> null;
        };
        if (reportName == null) {
            System.err.println("Invalid report choice.");
            return;
        }
        String defaultFile = "./" + reportName + ".csv";
        String out = prompt("Output CSV path [Enter for " + defaultFile + "]: ");
        if (out == null) {
            return;
        }
        String finalPath = out.isEmpty() ? defaultFile : out;
        try {
            Path exported = reports.exportReportCsv(reportName, Path.of(finalPath));
            System.out.println("Exported '" + reportName + "' report to " + exported.toAbsolutePath().normalize());
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Export failed: " + e.getMessage());
        }
    }

    // -------------------- Classic Command Mode --------------------

    private void runCommandMode() throws IOException {
        System.out.println();
        System.out.println("Entered Command Mode. Type 'help' for commands, 'back' for menu, or 'exit' to quit.");
        while (!commands.isExitRequested()) {
            String line = prompt("cinema> ");
            if (line == null || "back".equalsIgnoreCase(line) || "menu".equalsIgnoreCase(line)) {
                return;
            }
            if (line.isEmpty()) {
                continue;
            }
            try {
                List<String> tokens = CommandTokenizer.tokenize(line);
                registry.dispatch(tokens);
            } catch (IllegalArgumentException e) {
                System.err.println("Error: " + e.getMessage());
            }
        }
    }

    // -------------------- Helpers --------------------

    private void persistIfFileMode() {
        if (manager.getStorage().modeName().startsWith("db")) {
            return;
        }
        try {
            manager.saveNow();
        } catch (IOException e) {
            System.err.println("Warning: immediate save failed (" + e.getMessage() + "). Will retry on auto-save/exit.");
        }
    }

    private void printMovies(List<Movie> movies) {
        System.out.println();
        if (movies.isEmpty()) {
            System.out.println("No movies found.");
            return;
        }
        System.out.println("=== Movies (" + movies.size() + ") ===");
        movies.forEach(m -> System.out.println("  " + m));
    }

    private void printSessions(List<Session> sessions) {
        System.out.println();
        if (sessions.isEmpty()) {
            System.out.println("No sessions found.");
            return;
        }
        System.out.println("=== Sessions (" + sessions.size() + ") ===");
        sessions.forEach(s -> System.out.println("  " + s));
    }

    private String prompt(String label) throws IOException {
        System.out.print(label);
        System.out.flush();
        String line = reader.readLine();
        return line == null ? null : line.trim();
    }

    private String promptOptional(String label) throws IOException {
        String value = prompt(label);
        if (value == null || value.isEmpty()) {
            return null;
        }
        return value;
    }

    private Integer promptOptionalInt(String label) throws IOException {
        while (true) {
            String raw = promptOptional(label);
            if (raw == null) {
                return null;
            }
            try {
                return Integer.parseInt(raw);
            } catch (NumberFormatException e) {
                System.err.println("Please enter a valid whole number (or press Enter to skip).");
            }
        }
    }

    private Integer promptRequiredInt(String label) throws IOException {
        while (true) {
            String raw = prompt(label);
            if (isCancelled(raw)) {
                return null;
            }
            try {
                return Integer.parseInt(raw);
            } catch (NumberFormatException e) {
                System.err.println("Please enter a valid whole number (or 0 to cancel).");
            }
        }
    }

    private Double promptOptionalDouble(String label) throws IOException {
        while (true) {
            String raw = promptOptional(label);
            if (raw == null) {
                return null;
            }
            try {
                return Double.parseDouble(raw);
            } catch (NumberFormatException e) {
                System.err.println("Please enter a valid number (or press Enter to skip).");
            }
        }
    }

    private static boolean isCancelled(String input) {
        return input == null || "0".equals(input);
    }

    private static List<String> parseSeatList(String raw) {
        return Arrays.stream(raw.split("[,\\s]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.toUpperCase(Locale.ENGLISH))
                .toList();
    }
}
