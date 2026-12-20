package com.cinema.service;

import com.cinema.model.Booking;
import com.cinema.model.SeatStatus;
import com.cinema.repository.CsvUtils;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Builds analytical reports using Java Streams, lambdas, method references, and Comparator.comparing.
 */
public class ReportService {
    private final CinemaManager manager;

    public ReportService(CinemaManager manager) {
        this.manager = manager;
    }

    public record OccupancyRow(
            String sessionId,
            String movieTitle,
            String hallName,
            String dateTime,
            int totalSeats,
            long reservedSeats,
            long blockedSeats,
            long availableSeats,
            double occupancyPercent
    ) {
    }

    public record PopularMovieRow(
            String movieId,
            String title,
            String genre,
            long activeBookings,
            int seatsSold,
            double revenue
    ) {
    }

    public record RevenueRow(
            String hallName,
            long activeBookings,
            long cancelledBookings,
            int seatsSold,
            double totalRevenue
    ) {
    }

    public record CustomerActivityRow(
            String customerName,
            long activeBookings,
            long cancelledBookings,
            int activeSeats,
            double activeSpend
    ) {
    }

    public List<OccupancyRow> occupancyReport() {
        return manager.getAllSessions().stream()
                .map(s -> new OccupancyRow(
                        s.getSessionId(),
                        s.getMovie().title(),
                        s.getHallName(),
                        s.getDateTime(),
                        s.getTotalSeatCount(),
                        s.countByStatus(SeatStatus.RESERVED),
                        s.countByStatus(SeatStatus.BLOCKED),
                        s.countByStatus(SeatStatus.AVAILABLE),
                        s.getOccupancyPercentage()
                ))
                .sorted(Comparator.comparingDouble(OccupancyRow::occupancyPercent).reversed()
                        .thenComparing(OccupancyRow::sessionId))
                .toList();
    }

    public List<PopularMovieRow> popularMoviesReport() {
        Map<String, List<Booking>> activeByMovie = manager.getAllBookings().stream()
                .filter(Booking::isActive)
                .collect(Collectors.groupingBy(b -> b.getSession().getMovie().movieId()));

        return manager.getAllMovies().stream()
                .map(movie -> {
                    List<Booking> bookings = activeByMovie.getOrDefault(movie.movieId(), List.of());
                    long bookingCount = bookings.size();
                    int seatsSold = bookings.stream()
                            .mapToInt(b -> b.getReservedSeats().size())
                            .sum();
                    double revenue = bookings.stream()
                            .mapToDouble(Booking::getTotalPrice)
                            .sum();
                    return new PopularMovieRow(movie.movieId(), movie.title(), movie.genre(), bookingCount, seatsSold, revenue);
                })
                .sorted(Comparator.comparingInt(PopularMovieRow::seatsSold)
                        .thenComparingDouble(PopularMovieRow::revenue)
                        .reversed()
                        .thenComparing(PopularMovieRow::title))
                .toList();
    }

    public List<RevenueRow> revenueByHallReport() {
        Map<String, List<Booking>> byHall = manager.getAllBookings().stream()
                .collect(Collectors.groupingBy(b -> b.getSession().getHallName()));

        return byHall.entrySet().stream()
                .map(entry -> {
                    List<Booking> list = entry.getValue();
                    long active = list.stream().filter(Booking::isActive).count();
                    long cancelled = list.stream().filter(b -> !b.isActive()).count();
                    int seatsSold = list.stream()
                            .filter(Booking::isActive)
                            .mapToInt(b -> b.getReservedSeats().size())
                            .sum();
                    double totalRevenue = list.stream()
                            .filter(Booking::isActive)
                            .mapToDouble(Booking::getTotalPrice)
                            .sum();
                    return new RevenueRow(entry.getKey(), active, cancelled, seatsSold, totalRevenue);
                })
                .sorted(Comparator.comparingDouble(RevenueRow::totalRevenue).reversed()
                        .thenComparing(RevenueRow::hallName))
                .toList();
    }

    public List<CustomerActivityRow> customerActivityReport() {
        Map<String, List<Booking>> byCustomer = manager.getAllBookings().stream()
                .collect(Collectors.groupingBy(Booking::getCustomerName));

        return byCustomer.entrySet().stream()
                .map(entry -> {
                    List<Booking> list = entry.getValue();
                    long active = list.stream().filter(Booking::isActive).count();
                    long cancelled = list.stream().filter(b -> !b.isActive()).count();
                    int activeSeats = list.stream()
                            .filter(Booking::isActive)
                            .mapToInt(b -> b.getReservedSeats().size())
                            .sum();
                    double spend = list.stream()
                            .filter(Booking::isActive)
                            .mapToDouble(Booking::getTotalPrice)
                            .sum();
                    return new CustomerActivityRow(entry.getKey(), active, cancelled, activeSeats, spend);
                })
                .sorted(Comparator.comparingInt(CustomerActivityRow::activeSeats).reversed()
                        .thenComparing(CustomerActivityRow::customerName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public String formatOccupancyReport() {
        List<OccupancyRow> rows = occupancyReport();
        if (rows.isEmpty()) {
            return "No sessions available for occupancy report.";
        }
        StringBuilder sb = new StringBuilder("=== Session Occupancy Report ===\n");
        sb.append(String.format(Locale.ENGLISH, "%-6s %-26s %-8s %-17s %5s %4s %4s %5s %7s%n",
                "ID", "Movie", "Hall", "Date/Time", "Total", "Res", "Blk", "Avail", "Occ %"));
        for (OccupancyRow r : rows) {
            sb.append(String.format(Locale.ENGLISH, "%-6s %-26s %-8s %-17s %5d %4d %4d %5d %6.1f%%%n",
                    r.sessionId(), truncate(r.movieTitle(), 26), r.hallName(), r.dateTime(),
                    r.totalSeats(), r.reservedSeats(), r.blockedSeats(), r.availableSeats(), r.occupancyPercent()));
        }
        double avgOcc = rows.stream().mapToDouble(OccupancyRow::occupancyPercent).average().orElse(0.0);
        sb.append(String.format(Locale.ENGLISH, "Average occupancy: %.1f%% across %d session(s).", avgOcc, rows.size()));
        return sb.toString();
    }

    public String formatPopularMoviesReport() {
        List<PopularMovieRow> rows = popularMoviesReport();
        if (rows.isEmpty()) {
            return "No movies available for popular movies report.";
        }
        StringBuilder sb = new StringBuilder("=== Popular Movies Report ===\n");
        sb.append(String.format(Locale.ENGLISH, "%-5s %-28s %-15s %8s %6s %10s%n",
                "ID", "Title", "Genre", "Bookings", "Seats", "Revenue"));
        for (PopularMovieRow r : rows) {
            sb.append(String.format(Locale.ENGLISH, "%-5s %-28s %-15s %8d %6d %10.2f%n",
                    r.movieId(), truncate(r.title(), 28), truncate(r.genre(), 15),
                    r.activeBookings(), r.seatsSold(), r.revenue()));
        }
        return sb.toString().stripTrailing();
    }

    public String formatRevenueReport() {
        List<RevenueRow> rows = revenueByHallReport();
        if (rows.isEmpty()) {
            return "No bookings available for revenue report.";
        }
        StringBuilder sb = new StringBuilder("=== Revenue by Hall Report ===\n");
        sb.append(String.format(Locale.ENGLISH, "%-12s %8s %10s %6s %12s%n",
                "Hall", "Active", "Cancelled", "Seats", "Revenue"));
        for (RevenueRow r : rows) {
            sb.append(String.format(Locale.ENGLISH, "%-12s %8d %10d %6d %12.2f%n",
                    r.hallName(), r.activeBookings(), r.cancelledBookings(), r.seatsSold(), r.totalRevenue()));
        }
        double grandTotal = rows.stream().mapToDouble(RevenueRow::totalRevenue).sum();
        sb.append(String.format(Locale.ENGLISH, "Total active revenue: %.2f", grandTotal));
        return sb.toString();
    }

    public String formatCustomerActivityReport() {
        List<CustomerActivityRow> rows = customerActivityReport();
        if (rows.isEmpty()) {
            return "No bookings available for customer activity report.";
        }
        StringBuilder sb = new StringBuilder("=== Customer Activity Report ===\n");
        sb.append(String.format(Locale.ENGLISH, "%-24s %8s %10s %6s %10s%n",
                "Customer", "Active", "Cancelled", "Seats", "Spend"));
        for (CustomerActivityRow r : rows) {
            sb.append(String.format(Locale.ENGLISH, "%-24s %8d %10d %6d %10.2f%n",
                    truncate(r.customerName(), 24), r.activeBookings(), r.cancelledBookings(), r.activeSeats(), r.activeSpend()));
        }
        return sb.toString().stripTrailing();
    }

    public Path exportReportCsv(String reportName, Path outPath) throws IOException {
        if (reportName == null || reportName.trim().isEmpty()) {
            throw new IllegalArgumentException("Report name cannot be empty.");
        }
        String key = reportName.trim().toLowerCase(Locale.ENGLISH);
        List<String> lines = new ArrayList<>();

        switch (key) {
            case "occupancy" -> {
                lines.add(CsvUtils.joinRow("sessionId", "movieTitle", "hallName", "dateTime",
                        "totalSeats", "reservedSeats", "blockedSeats", "availableSeats", "occupancyPercent"));
                occupancyReport().forEach(r -> lines.add(CsvUtils.joinRow(
                        r.sessionId(), r.movieTitle(), r.hallName(), r.dateTime(),
                        String.valueOf(r.totalSeats()), String.valueOf(r.reservedSeats()),
                        String.valueOf(r.blockedSeats()), String.valueOf(r.availableSeats()),
                        String.format(Locale.ENGLISH, "%.2f", r.occupancyPercent()))));
            }
            case "popular-movies", "popular" -> {
                lines.add(CsvUtils.joinRow("movieId", "title", "genre", "activeBookings", "seatsSold", "revenue"));
                popularMoviesReport().forEach(r -> lines.add(CsvUtils.joinRow(
                        r.movieId(), r.title(), r.genre(),
                        String.valueOf(r.activeBookings()), String.valueOf(r.seatsSold()),
                        String.format(Locale.ENGLISH, "%.2f", r.revenue()))));
            }
            case "revenue" -> {
                lines.add(CsvUtils.joinRow("hallName", "activeBookings", "cancelledBookings", "seatsSold", "totalRevenue"));
                revenueByHallReport().forEach(r -> lines.add(CsvUtils.joinRow(
                        r.hallName(), String.valueOf(r.activeBookings()), String.valueOf(r.cancelledBookings()),
                        String.valueOf(r.seatsSold()), String.format(Locale.ENGLISH, "%.2f", r.totalRevenue()))));
            }
            case "customer-activity", "customers" -> {
                lines.add(CsvUtils.joinRow("customerName", "activeBookings", "cancelledBookings", "activeSeats", "activeSpend"));
                customerActivityReport().forEach(r -> lines.add(CsvUtils.joinRow(
                        r.customerName(), String.valueOf(r.activeBookings()), String.valueOf(r.cancelledBookings()),
                        String.valueOf(r.activeSeats()), String.format(Locale.ENGLISH, "%.2f", r.activeSpend()))));
            }
            default -> throw new IllegalArgumentException(
                    "Unknown report '" + reportName + "'. Valid options: occupancy, popular-movies, revenue, customer-activity.");
        }

        CsvUtils.atomicWrite(outPath, lines);
        return outPath;
    }

    private static String truncate(String text, int maxLength) {
        if (text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength - 3) + "...";
    }
}
