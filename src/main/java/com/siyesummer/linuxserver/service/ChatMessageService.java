package com.siyesummer.linuxserver.service;

import com.siyesummer.linuxserver.config.ChatStorageProperties;
import com.siyesummer.linuxserver.dto.ChatHistoryQueryRequest;
import com.siyesummer.linuxserver.dto.ChatHistoryResponse;
import com.siyesummer.linuxserver.dto.ChatMessageCreateRequest;
import com.siyesummer.linuxserver.dto.ChatMessageDto;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class ChatMessageService {

    private static final ZoneId CHINA_ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter RESPONSE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter SECOND_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter MILLIS_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    private final JdbcTemplate jdbcTemplate;
    private final ChatStorageProperties properties;

    public ChatMessageService(JdbcTemplate jdbcTemplate, ChatStorageProperties properties) {
        this.jdbcTemplate = jdbcTemplate;
        this.properties = properties;
    }

    public ChatMessageDto saveMessage(ChatMessageCreateRequest request, String requestClientIp) {
        String roomCode = normalizeRoomCode(request.getRoomCode());
        String messageId = StringUtils.hasText(request.getMessageId())
                ? request.getMessageId().trim()
                : UUID.randomUUID().toString();

        String senderId = trimToNull(request.getSenderId());
        String clientIp = normalizeClientIp(requestClientIp);
        String userName = trimToNull(request.getUserName());
        String content = request.getContent().trim();
        String sendTime = normalizeSendTime(request.getSendTime());
        String type = normalizeType(request.getType());
        String createdAt = currentChinaTime();

        try {
            jdbcTemplate.update("""
                            INSERT INTO chat_message (room_code, message_id, sender_id, client_ip, user_name, content, send_time, type, created_at)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                            """,
                    roomCode,
                    messageId,
                    senderId,
                    clientIp,
                    userName,
                    content,
                    sendTime,
                    type,
                    createdAt
            );
        } catch (DuplicateKeyException ignored) {
            // The same message may be submitted by both clients during a rolling migration.
            if (clientIp != null) {
                jdbcTemplate.update("""
                                UPDATE chat_message
                                SET client_ip = ?
                                WHERE room_code = ? AND message_id = ? AND client_ip IS NULL
                                """,
                        clientIp,
                        roomCode,
                        messageId
                );
            }
        }

        ChatMessageDto saved = findByMessageId(roomCode, messageId, clientIp);
        if (saved == null) {
            throw new IllegalStateException("Failed to load saved chat message.");
        }
        return saved;
    }

    public ChatHistoryResponse queryMessages(ChatHistoryQueryRequest request, String requestClientIp) {
        String roomCode = normalizeRoomCode(request.getRoomCode());
        int pageSize = normalizePageSize(request.getPageSize());
        Long beforeId = request.getBeforeId();
        String clientIp = normalizeClientIp(requestClientIp);

        long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM chat_message WHERE room_code = ?",
                Long.class,
                roomCode
        );

        List<ChatMessageRow> rows;
        if (beforeId == null) {
            rows = jdbcTemplate.query("""
                            SELECT id, room_code, message_id, sender_id, client_ip, user_name, content, send_time, type
                            FROM chat_message
                            WHERE room_code = ?
                            ORDER BY id DESC
                            LIMIT ?
                            """,
                    chatMessageRowMapper(),
                    roomCode,
                    pageSize + 1
            );
        } else {
            rows = jdbcTemplate.query("""
                            SELECT id, room_code, message_id, sender_id, client_ip, user_name, content, send_time, type
                            FROM chat_message
                            WHERE room_code = ? AND id < ?
                            ORDER BY id DESC
                            LIMIT ?
                            """,
                    chatMessageRowMapper(),
                    roomCode,
                    beforeId,
                    pageSize + 1
            );
        }

        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = new ArrayList<>(rows.subList(0, pageSize));
        } else {
            rows = new ArrayList<>(rows);
        }
        Collections.reverse(rows);

        Long nextBeforeId = rows.isEmpty() ? null : rows.getFirst().id();
        List<ChatMessageDto> records = rows.stream()
                .map(row -> toDto(row, clientIp))
                .toList();

        return new ChatHistoryResponse(
                roomCode,
                total,
                pageSize,
                nextBeforeId,
                hasMore,
                currentChinaTime(),
                records
        );
    }

    private ChatMessageDto findByMessageId(String roomCode, String messageId, String clientIp) {
        List<ChatMessageRow> results = jdbcTemplate.query("""
                        SELECT id, room_code, message_id, sender_id, client_ip, user_name, content, send_time, type
                        FROM chat_message
                        WHERE room_code = ? AND message_id = ?
                        LIMIT 1
                        """,
                chatMessageRowMapper(),
                roomCode,
                messageId
        );
        return results.isEmpty() ? null : toDto(results.getFirst(), clientIp);
    }

    private RowMapper<ChatMessageRow> chatMessageRowMapper() {
        return (rs, rowNum) -> new ChatMessageRow(
                rs.getLong("id"),
                rs.getString("room_code"),
                rs.getString("message_id"),
                rs.getString("sender_id"),
                rs.getString("client_ip"),
                rs.getString("user_name"),
                rs.getString("content"),
                rs.getString("send_time"),
                rs.getString("type")
        );
    }

    private ChatMessageDto toDto(ChatMessageRow row, String requestClientIp) {
        boolean isSelf = requestClientIp != null && requestClientIp.equals(row.clientIp());
        return new ChatMessageDto(
                row.id(),
                row.roomCode(),
                row.messageId(),
                row.senderId(),
                row.userName(),
                row.content(),
                row.sendTime(),
                row.type(),
                isSelf
        );
    }

    private int normalizePageSize(Integer pageSize) {
        int actualPageSize = pageSize == null ? properties.getDefaultPageSize() : pageSize;
        actualPageSize = Math.max(1, actualPageSize);
        return Math.min(actualPageSize, properties.getMaxPageSize());
    }

    private String normalizeRoomCode(String roomCode) {
        return StringUtils.hasText(roomCode) ? roomCode.trim() : properties.getDefaultRoomCode();
    }

    private String normalizeType(String type) {
        return StringUtils.hasText(type) ? type.trim().toUpperCase(Locale.ROOT) : "USER";
    }

    private String normalizeSendTime(String rawSendTime) {
        if (!StringUtils.hasText(rawSendTime)) {
            return currentChinaTime();
        }

        String value = rawSendTime.trim();
        try {
            return SECOND_TIME_FORMATTER.format(OffsetDateTime.parse(value).atZoneSameInstant(CHINA_ZONE));
        } catch (DateTimeParseException ignored) {
        }

        try {
            return SECOND_TIME_FORMATTER.format(Instant.parse(value).atZone(CHINA_ZONE));
        } catch (DateTimeParseException ignored) {
        }

        try {
            return SECOND_TIME_FORMATTER.format(LocalDateTime.parse(value.replace('T', ' '), MILLIS_TIME_FORMATTER));
        } catch (DateTimeParseException ignored) {
        }

        try {
            return SECOND_TIME_FORMATTER.format(LocalDateTime.parse(value.replace('T', ' '), SECOND_TIME_FORMATTER));
        } catch (DateTimeParseException ignored) {
        }

        return value;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private String normalizeClientIp(String value) {
        String clientIp = trimToNull(value);
        if (clientIp == null) {
            return null;
        }
        return clientIp.length() <= 45 ? clientIp : clientIp.substring(0, 45);
    }

    private String currentChinaTime() {
        return RESPONSE_TIME_FORMATTER.format(LocalDateTime.now(CHINA_ZONE));
    }

    private record ChatMessageRow(long id,
                                  String roomCode,
                                  String messageId,
                                  String senderId,
                                  String clientIp,
                                  String userName,
                                  String content,
                                  String sendTime,
                                  String type) {
    }
}
