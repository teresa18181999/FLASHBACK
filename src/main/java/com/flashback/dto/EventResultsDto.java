package com.flashback.dto;

import java.util.List;

public record EventResultsDto(
        long eventId,
        List<PhotoResultDto> photos,
        List<Long> winningPhotoIds,
        List<Long> completedChallengeIds
) {
    public EventResultsDto {
        photos = List.copyOf(photos);
        winningPhotoIds = List.copyOf(winningPhotoIds);
        completedChallengeIds = List.copyOf(completedChallengeIds);
    }
}