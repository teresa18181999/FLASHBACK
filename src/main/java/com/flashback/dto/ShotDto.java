package com.flashback.dto;

import java.util.List;

public record ShotDto(long userId, int shotsTaken, List<Integer> shotNumbers) {
    public ShotDto {
        shotNumbers = List.copyOf(shotNumbers);
    }
}
