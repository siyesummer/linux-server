package com.siyesummer.linuxserver.dto;

import java.util.List;

public record LogQueryResponse(
        String service,
        long total,
        int page,
        int pageSize,
        boolean truncated,
        boolean ipVisible,
        String generatedAt,
        List<LogLineDto> records
) {
}