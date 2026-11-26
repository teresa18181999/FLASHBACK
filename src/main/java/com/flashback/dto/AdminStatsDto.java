package com.flashback.dto;

public record AdminStatsDto(long users, long events, long photos, long pendingReports, long activeEvents) {
}