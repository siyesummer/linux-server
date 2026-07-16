package com.siyesummer.linuxserver.dto;

public record ChatMessageDto(
        long id,
        String roomCode,
        String messageId,
        String senderId,
        String userName,
        String content,
        String sendTime,
        String type,
        boolean isSelf
) {
}
