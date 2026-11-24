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
        LocalDateTime createdAt
) {
}