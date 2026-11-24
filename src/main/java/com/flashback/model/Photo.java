package com.flashback.model;

import java.time.LocalDateTime;

public record Photo(
        long id,
        long eventId,
        long userId,
        Long challengeId,
        int shotNumber,
        String storagePath,
        LocalDateTime takenAt,
        boolean withdrawn
) {
}