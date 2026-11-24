package com.flashback.dto;

import java.time.LocalDateTime;

public record UpdateEventRequest(
        Long typeId,
        String name,
        LocalDateTime startsAt,
        LocalDateTime revealsAt,
        Integer maxPhotos
) {
}
