package com.siyesummer.linuxserver.dto;

import java.util.List;

public record ChatHistoryResponse(
        String roomCode,
        long total,
        int pageSize,
        Long nextBeforeId,
        boolean hasMore,
        String generatedAt,
        List<ChatMessageDto> records
) {
}
