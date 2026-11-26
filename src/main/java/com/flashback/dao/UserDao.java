package com.flashback.dao;

import com.flashback.model.User;

import java.util.Optional;

public interface UserDao extends CrudDao<Long, User> {
    Optional<User> findByEmail(String email);

    Optional<User> findByIdForUpdate(long id);

    void updateAvatar(long id, String path);
}