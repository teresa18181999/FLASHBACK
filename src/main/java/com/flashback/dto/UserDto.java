package com.flashback.dto;

import java.time.LocalDateTime;

public record UserDto(
        long id,
        String name,
        String email,
        String bio,
        String role,
        boolean blocked,
        boolean showNameOnPhotos,
        boolean appNotifications,
        LocalDateTime createdAt,
        boolean hasAvatar
) {
}