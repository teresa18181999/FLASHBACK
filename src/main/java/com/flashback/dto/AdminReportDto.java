package com.flashback.dto;

import java.time.LocalDateTime;

public record AdminReportDto(long id, long photoId, long userId, String reason, String status,
                             LocalDateTime createdAt, long authorId, String authorName, String eventName,
                             boolean photoRevealed, boolean photoWithdrawn, String reporterName) {
}