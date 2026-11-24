package com.flashback.dto;

import java.time.LocalDateTime;

public record VoteDto(long eventId, long userId, long photoId, LocalDateTime castAt) {
}