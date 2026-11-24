package com.flashback.model;

import java.time.LocalDateTime;

public record Participant(
        long eventId,
        long userId,
        ParticipantStatus status,
        int shotsTaken,
        LocalDateTime joinedAt
) {
}