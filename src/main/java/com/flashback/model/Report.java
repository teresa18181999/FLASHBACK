package com.flashback.model;

import java.time.LocalDateTime;

public record Report(
        long id,
        long photoId,
        long userId,
        String reason,
        ReportStatus status,
        LocalDateTime createdAt
) {
}