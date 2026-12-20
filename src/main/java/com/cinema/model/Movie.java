package com.cinema.model;

import com.cinema.annotation.NotBlank;
import com.cinema.annotation.Range;
import com.cinema.annotation.Validator;

import java.util.Locale;

/**
 * Immutable movie entity represented as a Java record with runtime validation annotations.
 */
public record Movie(
        @NotBlank(message = "Movie ID cannot be empty.") String movieId,
        @NotBlank(message = "Movie title cannot be empty.") String title,
        @NotBlank(message = "Movie genre cannot be empty.") String genre,
        @Range(min = 1, max = 600, message = "Movie duration must be between 1 and 600 minutes.") int durationMinutes
) {
    public Movie {
        if (movieId != null) {
            movieId = movieId.trim().toUpperCase(Locale.ENGLISH);
        }
        if (title != null) {
            title = title.trim();
        }
        if (genre != null) {
            genre = genre.trim();
        }
        Validator.validate(new ValidationView(movieId, title, genre, durationMinutes));
        if (movieId.contains("|") || movieId.contains("\n") || movieId.contains("\r")) {
            throw new IllegalArgumentException("Movie ID cannot contain '|' or line breaks.");
        }
    }

    private static final class ValidationView {
        @NotBlank(message = "Movie ID cannot be empty.")
        private final String movieId;
        @NotBlank(message = "Movie title cannot be empty.")
        private final String title;
        @NotBlank(message = "Movie genre cannot be empty.")
        private final String genre;
        @Range(min = 1, max = 600, message = "Movie duration must be between 1 and 600 minutes.")
        private final int durationMinutes;

        private ValidationView(String movieId, String title, String genre, int durationMinutes) {
            this.movieId = movieId;
            this.title = title;
            this.genre = genre;
            this.durationMinutes = durationMinutes;
        }
    }

    @Override
    public String toString() {
        return movieId + " - " + title + " (" + genre + ", " + durationMinutes + " min)";
    }
}
