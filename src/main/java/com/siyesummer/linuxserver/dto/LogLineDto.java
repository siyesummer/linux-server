package com.siyesummer.linuxserver.dto;

public record LogLineDto(
        String id,
        String source,
        String level,
        String timestamp,
        long lineNo,
        String content
) {
}
