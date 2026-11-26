package com.flashback.model;

import java.time.LocalDateTime;

public record User(
        long id,
        String name,
        String email,
        String passwordHash,
        String bio,
        UserRole role,
        boolean blocked,
        boolean showNameOnPhotos,
        boolean appNotifications,
        LocalDateTime createdAt,
        String avatarPath
) {
    public User(long id, String name, String email, String passwordHash, String bio, UserRole role,
                boolean blocked, boolean showNameOnPhotos, boolean appNotifications, LocalDateTime createdAt) {
        this(id, name, email, passwordHash, bio, role, blocked, showNameOnPhotos, appNotifications, createdAt, null);
    }
}