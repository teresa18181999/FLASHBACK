package com.flashback.dto;

import java.time.LocalDateTime;

public record ReportDto(
        long id,
        long photoId,
        long userId,
        String reason,
        String status,
        LocalDateTime createdAt
) {
}