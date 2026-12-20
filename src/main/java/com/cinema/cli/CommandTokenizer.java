package com.cinema.cli;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Splits interactive command lines respecting quotes and extracts --flag value options.
 */
public final class CommandTokenizer {
    private CommandTokenizer() {
    }

    public static List<String> tokenize(String line) {
        List<String> tokens = new ArrayList<>();
        if (line == null || line.trim().isEmpty()) {
            return tokens;
        }

        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        char quoteChar = '\0';
        boolean hasToken = false;

        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == quoteChar) {
                    inQuotes = false;
                } else if (ch == '\\' && i + 1 < line.length() && line.charAt(i + 1) == quoteChar) {
                    current.append(quoteChar);
                    i++;
                } else {
                    current.append(ch);
                }
            } else {
                if (ch == '"' || ch == '\'') {
                    inQuotes = true;
                    quoteChar = ch;
                    hasToken = true;
                } else if (Character.isWhitespace(ch)) {
                    if (hasToken) {
                        tokens.add(current.toString());
                        current.setLength(0);
                        hasToken = false;
                    }
                } else {
                    current.append(ch);
                    hasToken = true;
                }
            }
        }

        if (inQuotes) {
            throw new IllegalArgumentException("Unclosed quote in command input.");
        }
        if (hasToken) {
            tokens.add(current.toString());
        }
        return tokens;
    }

    public static Map<String, String> parseFlags(List<String> args) {
        Map<String, String> flags = new LinkedHashMap<>();
        for (int i = 0; i < args.size(); i++) {
            String token = args.get(i);
            if (!token.startsWith("--") || token.length() <= 2) {
                throw new IllegalArgumentException("Unexpected argument '" + token + "'. Options must start with '--'.");
            }
            String key = token.substring(2).toLowerCase(Locale.ENGLISH);
            if (i + 1 >= args.size() || args.get(i + 1).startsWith("--")) {
                throw new IllegalArgumentException("Option '--" + key + "' requires a value.");
            }
            flags.put(key, args.get(++i));
        }
        return flags;
    }
}
