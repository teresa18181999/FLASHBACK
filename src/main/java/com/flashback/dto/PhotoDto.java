package com.flashback.dto;

import java.time.LocalDateTime;

public record PhotoDto(
        long id,
        long eventId,
        long userId,
        Long challengeId,
        int shotNumber,
        LocalDateTime takenAt,
        boolean withdrawn
) {
}