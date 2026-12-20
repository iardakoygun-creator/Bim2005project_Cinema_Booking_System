package com.cinema.repository;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Thread-safe in-memory implementation of {@link Repository} backed by a {@link ConcurrentHashMap}.
 * Subclasses or coordinators handle persisting snapshots to CSV files.
 */
public class InMemoryRepository<T> implements Repository<T, String> {
    private final Map<String, T> store = new ConcurrentHashMap<>();
    private final Function<T, String> idExtractor;

    public InMemoryRepository(Function<T, String> idExtractor) {
        this.idExtractor = idExtractor;
    }

    private static String normalize(String id) {
        return id == null ? "" : id.trim().toUpperCase(Locale.ENGLISH);
    }

    @Override
    public T save(T entity) {
        String key = normalize(idExtractor.apply(entity));
        if (key.isEmpty()) {
            throw new IllegalArgumentException("Entity ID cannot be blank.");
        }
        store.put(key, entity);
        return entity;
    }

    @Override
    public Optional<T> findById(String id) {
        if (id == null || id.trim().isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(store.get(normalize(id)));
    }

    @Override
    public List<T> findAll() {
        return store.values().stream().toList();
    }

    @Override
    public boolean deleteById(String id) {
        if (id == null || id.trim().isEmpty()) {
            return false;
        }
        return store.remove(normalize(id)) != null;
    }

    @Override
    public boolean existsById(String id) {
        if (id == null || id.trim().isEmpty()) {
            return false;
        }
        return store.containsKey(normalize(id));
    }

    @Override
    public long count() {
        return store.size();
    }

    @Override
    public void clear() {
        store.clear();
    }
}
