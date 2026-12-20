package com.cinema.cli;

import com.cinema.annotation.Command;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Discovers and dispatches methods annotated with {@link Command} via reflection.
 */
public class CommandRegistry {
    private final Map<String, RegisteredCommand> commands = new TreeMap<>();

    public record RegisteredCommand(
            String name,
            String usage,
            String description,
            Object target,
            Method method
    ) {
    }

    public void register(Object handler) {
        for (Method method : handler.getClass().getDeclaredMethods()) {
            Command annotation = method.getAnnotation(Command.class);
            if (annotation == null) {
                continue;
            }
            String key = annotation.name().trim().toLowerCase(Locale.ENGLISH);
            method.setAccessible(true);
            commands.put(key, new RegisteredCommand(
                    key,
                    annotation.usage(),
                    annotation.description(),
                    handler,
                    method
            ));
        }
    }

    public List<RegisteredCommand> listCommands() {
        return commands.values().stream()
                .sorted(Comparator.comparing(RegisteredCommand::name))
                .toList();
    }

    public boolean dispatch(List<String> tokens) {
        if (tokens.isEmpty()) {
            return true;
        }

        // Support two-word commands (e.g., "movie add") and single-word commands (e.g., "help").
        RegisteredCommand cmd = null;
        int consumed = 0;

        if (tokens.size() >= 2) {
            String twoWord = (tokens.get(0) + " " + tokens.get(1)).toLowerCase(Locale.ENGLISH);
            if (commands.containsKey(twoWord)) {
                cmd = commands.get(twoWord);
                consumed = 2;
            }
        }
        if (cmd == null) {
            String oneWord = tokens.get(0).toLowerCase(Locale.ENGLISH);
            if (commands.containsKey(oneWord)) {
                cmd = commands.get(oneWord);
                consumed = 1;
            }
        }

        if (cmd == null) {
            System.err.println("Error: Unknown command '" + String.join(" ", tokens)
                    + "'. Type 'help' to see available commands.");
            return false;
        }

        List<String> remaining = tokens.subList(consumed, tokens.size());
        try {
            Map<String, String> flags = CommandTokenizer.parseFlags(remaining);
            cmd.method().invoke(cmd.target(), flags);
            return true;
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            System.err.println("Error: " + cause.getMessage());
            if (cause instanceof IllegalArgumentException && !cmd.usage().isEmpty()) {
                System.err.println("Usage: " + cmd.usage());
            }
            return false;
        } catch (IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage());
            if (!cmd.usage().isEmpty()) {
                System.err.println("Usage: " + cmd.usage());
            }
            return false;
        } catch (IllegalAccessException e) {
            System.err.println("Internal error executing command '" + cmd.name() + "': " + e.getMessage());
            return false;
        }
    }
}
