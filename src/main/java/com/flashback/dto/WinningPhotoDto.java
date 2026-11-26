package com.flashback.dto;

import java.time.LocalDateTime;

public record WinningPhotoDto(
        long photoId,
        long eventId,
        String eventName,
        long authorId,
        String authorName,
        int votes,
        LocalDateTime takenAt,
        boolean mine
) {
}