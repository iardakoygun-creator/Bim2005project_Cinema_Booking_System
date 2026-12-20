package com.cinema.model;

import com.cinema.annotation.NotBlank;
import com.cinema.annotation.Range;
import com.cinema.annotation.Validator;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * FIFO waitlist request stored in an ArrayDeque when a customer wants seats in a busy session.
 */
public record WaitlistEntry(
        String entryId,
        String sessionId,
        String customerName,
        int seatCount,
        LocalDateTime requestedAt
) {
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ENGLISH);

    public WaitlistEntry {
        entryId = entryId == null ? null : entryId.trim().toUpperCase(Locale.ENGLISH);
        sessionId = sessionId == null ? null : sessionId.trim().toUpperCase(Locale.ENGLISH);
        customerName = customerName == null ? null : customerName.trim();
        requestedAt = requestedAt == null ? LocalDateTime.now() : requestedAt;
        Validator.validate(new ValidationView(entryId, sessionId, customerName, seatCount));
    }

    private static final class ValidationView {
        @NotBlank(message = "Waitlist ID cannot be empty.")
        private final String entryId;
        @NotBlank(message = "Session ID cannot be empty.")
        private final String sessionId;
        @NotBlank(message = "Customer name cannot be empty.")
        private final String customerName;
        @Range(min = 1, max = 10, message = "Waitlist seat count must be between 1 and 10.")
        private final int seatCount;

        private ValidationView(String entryId, String sessionId, String customerName, int seatCount) {
            this.entryId = entryId;
            this.sessionId = sessionId;
            this.customerName = customerName;
            this.seatCount = seatCount;
        }
    }

    public String formattedRequestedAt() {
        return requestedAt.format(FORMATTER);
    }

    @Override
    public String toString() {
        return "[" + entryId + "] Session: " + sessionId
                + " | Customer: " + customerName
                + " | Seats Requested: " + seatCount
                + " | Requested At: " + formattedRequestedAt();
    }
}
