package com.flashback.model;

import java.time.LocalDateTime;

public record Event(
        long id,
        long typeId,
        long hostId,
        String name,
        LocalDateTime startsAt,
        LocalDateTime revealsAt,
        int maxPhotos,
        String invitationCode
) {
}