package com.flashback.dto;

import java.util.List;

public record ShotSummaryDto(long eventId, List<ShotDto> participants) {
    public ShotSummaryDto {
        participants = List.copyOf(participants);
    }
}
