package com.flashback.dto;

public record PhotoContentDto(String contentType, byte[] bytes) {
    public PhotoContentDto {
        bytes = bytes.clone();
    }

    @Override
    public byte[] bytes() {
        return bytes.clone();
    }
}