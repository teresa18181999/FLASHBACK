package com.flashback.dao;

import java.util.List;
import java.util.Optional;

public interface CrudDao<K, T> {
    Optional<T> findById(K id);

    List<T> findAll();

    T create(T entity);

    T update(T entity);

    boolean deleteById(K id);
}