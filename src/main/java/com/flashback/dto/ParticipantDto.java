package com.flashback.dto;

import java.time.LocalDateTime;

public record ParticipantDto(
        long eventId,
        long userId,
        String name,
        String status,
        int shotsTaken,
        LocalDateTime joinedAt
) {
}