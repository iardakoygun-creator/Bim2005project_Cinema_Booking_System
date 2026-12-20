package com.cinema.repository;

import java.util.List;
import java.util.Optional;

/**
 * Generic repository contract implemented by both file-backed (CSV) and JDBC (H2) storage layers.
 *
 * @param <T>  entity type
 * @param <ID> identifier type
 */
public interface Repository<T, ID> {
    T save(T entity);

    Optional<T> findById(ID id);

    List<T> findAll();

    boolean deleteById(ID id);

    boolean existsById(ID id);

    long count();

    void clear();
}
