package com.flashback.dto;

import java.time.LocalDateTime;

public record CreateEventRequest(
        long typeId,
        String name,
        LocalDateTime startsAt,
        LocalDateTime revealsAt,
        int maxPhotos
) {
}