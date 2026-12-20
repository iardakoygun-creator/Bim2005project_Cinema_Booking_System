package com.cinema.annotation;

import java.lang.reflect.Field;

/**
 * Validates fields annotated with {@link NotBlank} and {@link Range} at runtime.
 */
public final class Validator {
    private Validator() {
    }

    public static void validate(Object target) {
        if (target == null) {
            throw new IllegalArgumentException("Object to validate cannot be null.");
        }

        Class<?> type = target.getClass();
        for (Field field : type.getDeclaredFields()) {
            boolean hasNotBlank = field.isAnnotationPresent(NotBlank.class);
            boolean hasRange = field.isAnnotationPresent(Range.class);
            if (!hasNotBlank && !hasRange) {
                continue;
            }

            field.setAccessible(true);
            Object value;
            try {
                value = field.get(target);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("Cannot access field '" + field.getName() + "' for validation.", e);
            }

            if (hasNotBlank) {
                NotBlank rule = field.getAnnotation(NotBlank.class);
                if (value == null || (value instanceof String s && s.trim().isEmpty())) {
                    throw new IllegalArgumentException(rule.message());
                }
            }

            if (hasRange) {
                Range rule = field.getAnnotation(Range.class);
                if (value instanceof Number number) {
                    double numericValue = number.doubleValue();
                    if (Double.isNaN(numericValue) || numericValue < rule.min() || numericValue > rule.max()) {
                        throw new IllegalArgumentException(rule.message());
                    }
                }
            }
        }
    }
}
