package com.flashback.model;

import java.time.LocalDateTime;

public record Vote(long eventId, long userId, long photoId, LocalDateTime castAt) {
}