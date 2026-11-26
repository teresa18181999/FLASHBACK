package com.flashback.dto;

import java.time.LocalDateTime;

public record EventDto(
        long id,
        long typeId,
        long hostId,
        String name,
        LocalDateTime startsAt,
        LocalDateTime revealsAt,
        int maxPhotos,
        boolean inProgress,
        boolean revealed
) {
}