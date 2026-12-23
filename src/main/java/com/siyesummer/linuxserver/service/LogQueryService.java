package com.siyesummer.linuxserver.service;

import com.siyesummer.linuxserver.config.ChatStorageProperties;
import com.siyesummer.linuxserver.config.LogQueryProperties;
import com.siyesummer.linuxserver.dto.LogLineDto;
import com.siyesummer.linuxserver.dto.LogQueryRequest;
import com.siyesummer.linuxserver.dto.LogQueryResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class LogQueryService {

    private static final String ALL_SERVICE_KEY = "all";
    private static final String CHAT_HISTORY_SERVICE_KEY = "chat-history";
    private static final String CHAT_HISTORY_DISPLAY_NAME = "easy-chat-history";
    private static final String CHAT_HISTORY_SOURCE_FILE = "chat_message";
    private static final DateTimeFormatter RESPONSE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter LOCAL_SECOND_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter LOCAL_MILLIS_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final DateTimeFormatter TIME_ONLY_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final Pattern TIMESTAMP_PATTERN = Pattern.compile(
            "(\\d{4}-\\d{2}-\\d{2}[ T]\\d{2}:\\d{2}:\\d{2}(?:[.,]\\d{3})?|\\d{2}:\\d{2}:\\d{2})");
    private static final Pattern LEVEL_PATTERN = Pattern.compile("\\b(TRACE|DEBUG|INFO|WARN|ERROR|FATAL)\\b",
            Pattern.CASE_INSENSITIVE);

    private final LogQueryProperties properties;
    private final JdbcTemplate jdbcTemplate;
    private final ChatStorageProperties chatStorageProperties;

    @Autowired
    public LogQueryService(LogQueryProperties properties,
                           JdbcTemplate jdbcTemplate,
                           ChatStorageProperties chatStorageProperties) {
        this.properties = properties;
        this.jdbcTemplate = jdbcTemplate;
        this.chatStorageProperties = chatStorageProperties;
    }

    LogQueryService(LogQueryProperties properties) {
        this(properties, null, null);
    }

    public LogQueryResponse query(LogQueryRequest request) {
        return query(request, false);
    }

    public LogQueryResponse query(LogQueryRequest request, boolean showIp) {
        String serviceKey = normalizeService(request.getService());
        int actualPage = request.getPage() == null ? 1 : Math.max(request.getPage(), 1);
        int requestedPageSize = request.getPageSize() == null ? 10 : request.getPageSize();
        int actualPageSize = Math.min(requestedPageSize, properties.getMaxLimit());

        List<ServiceFileTarget> targets = resolveTargets(serviceKey);
        List<MatchedLogLine> matchedLines = new ArrayList<>();

        for (ServiceFileTarget target : targets) {
            matchedLines.addAll(readMatchedLines(target, request.getKeyword(), request.getLevel(), showIp));
        }
        matchedLines.addAll(readChatHistoryLines(serviceKey, request.getKeyword(), request.getLevel(), showIp));

        matchedLines.sort(Comparator
                .comparing((MatchedLogLine line) -> parseSortableTime(line.timestamp()).orElse(LocalDateTime.MIN))
                .thenComparingLong(MatchedLogLine::sequence)
                .reversed());

        int total = matchedLines.size();
        int fromIndex = Math.min((actualPage - 1) * actualPageSize, total);
        int toIndex = Math.min(fromIndex + actualPageSize, total);
        boolean truncated = toIndex < total;
        List<LogLineDto> records = matchedLines.subList(fromIndex, toIndex).stream()
                .map(this::toDto)
                .toList();

        return new LogQueryResponse(
                serviceKey,
                total,
                actualPage,
                actualPageSize,
                truncated,
                showIp,
                RESPONSE_TIME_FORMATTER.format(LocalDateTime.now()),
                records
        );
    }

    private String normalizeService(String service) {
        if (!StringUtils.hasText(service)) {
            return ALL_SERVICE_KEY;
        }
        return service.trim().toLowerCase(Locale.ROOT);
    }

    private List<ServiceFileTarget> resolveTargets(String serviceKey) {
        Map<String, LogQueryProperties.ServiceProperties> configuredServices = properties.getServices();
        if (ALL_SERVICE_KEY.equals(serviceKey)) {
            List<ServiceFileTarget> targets = new ArrayList<>();
            configuredServices.forEach((key, value) -> value.getFiles().forEach(file -> targets.add(
                    new ServiceFileTarget(key, displayName(key, value), Path.of(file)))));
            return targets;
        }
        if (CHAT_HISTORY_SERVICE_KEY.equals(serviceKey)) {
            return List.of();
        }

        LogQueryProperties.ServiceProperties serviceProperties = configuredServices.get(serviceKey);
        if (serviceProperties == null) {
            throw new IllegalArgumentException("Unknown service: " + serviceKey);
        }

        return serviceProperties.getFiles().stream()
                .map(file -> new ServiceFileTarget(serviceKey, displayName(serviceKey, serviceProperties), Path.of(file)))
                .toList();
    }

    private String displayName(String key, LogQueryProperties.ServiceProperties value) {
        return StringUtils.hasText(value.getDisplayName()) ? value.getDisplayName() : key;
    }

    private List<MatchedLogLine> readChatHistoryLines(String serviceKey, String keyword, String level, boolean showIp) {
        if (jdbcTemplate == null || chatStorageProperties == null) {
            return List.of();
        }
        if (!(ALL_SERVICE_KEY.equals(serviceKey) || CHAT_HISTORY_SERVICE_KEY.equals(serviceKey))) {
            return List.of();
        }

        String normalizedLevel = StringUtils.hasText(level) ? level.trim().toUpperCase(Locale.ROOT) : null;
        if (normalizedLevel != null && !"INFO".equals(normalizedLevel)) {
            return List.of();
        }

        String normalizedKeyword = StringUtils.hasText(keyword) ? keyword.trim().toLowerCase(Locale.ROOT) : null;
        String roomCode = chatStorageProperties.getDefaultRoomCode();

        List<ChatHistoryRow> rows;
        if (normalizedKeyword == null) {
            rows = jdbcTemplate.query("""
                            SELECT id, room_code, sender_id, user_name, content, send_time
                            FROM chat_message
                            WHERE room_code = ?
                            """,
                    (rs, rowNum) -> new ChatHistoryRow(
                            rs.getLong("id"),
                            rs.getString("room_code"),
                            rs.getString("sender_id"),
                            rs.getString("user_name"),
                            rs.getString("content"),
                            rs.getString("send_time")
                    ),
                    roomCode
            );
        } else {
            String likeKeyword = "%" + normalizedKeyword + "%";
            rows = jdbcTemplate.query("""
                            SELECT id, room_code, sender_id, user_name, content, send_time
                            FROM chat_message
                            WHERE room_code = ?
                              AND (
                                  LOWER(COALESCE(user_name, '')) LIKE ?
                                  OR LOWER(COALESCE(sender_id, '')) LIKE ?
                                  OR LOWER(content) LIKE ?
                              )
                            """,
                    (rs, rowNum) -> new ChatHistoryRow(
                            rs.getLong("id"),
                            rs.getString("room_code"),
                            rs.getString("sender_id"),
                            rs.getString("user_name"),
                            rs.getString("content"),
                            rs.getString("send_time")
                    ),
                    roomCode,
                    likeKeyword,
                    likeKeyword,
                    likeKeyword
            );
        }

        return rows.stream()
                .map(row -> toChatHistoryLogLine(row, showIp))
                .filter(row -> normalizedKeyword == null || row.content().toLowerCase(Locale.ROOT).contains(normalizedKeyword))
                .toList();
    }

    private List<MatchedLogLine> readMatchedLines(ServiceFileTarget target,
                                                  String keyword,
                                                  String level, boolean showIp) {
        Path path = target.path();
        if (!Files.exists(path) || !Files.isRegularFile(path) || !Files.isReadable(path)) {
            return List.of();
        }

        String normalizedKeyword = StringUtils.hasText(keyword) ? keyword.trim().toLowerCase(Locale.ROOT) : null;
        String normalizedLevel = StringUtils.hasText(level) ? level.trim().toUpperCase(Locale.ROOT) : null;

        List<MatchedLogLine> matchedLines = new ArrayList<>();
        long sequenceSeed = System.nanoTime();

        // One forward scan keeps physical line numbers without a second pass
        // over the historical log. Skip probes before parsing and sorting.
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            long currentLineNo = 0;
            while ((line = reader.readLine()) != null) {
                currentLineNo++;
                // Filter and redact before keyword matching, counts and pagination.
                line = LogDisplayPolicy.visibleLine(target.serviceKey(), line);
                if (!StringUtils.hasText(line)) {
                    continue;
                }

                if (!showIp) line = GuestLogView.hideAddresses(line);
                String detectedLevel = detectLevel(line);
                if (normalizedLevel != null && !normalizedLevel.equals(detectedLevel)) {
                    continue;
                }
                if (normalizedKeyword != null && !line.toLowerCase(Locale.ROOT).contains(normalizedKeyword)) {
                    continue;
                }

                matchedLines.add(new MatchedLogLine(
                        sequenceSeed - currentLineNo,
                        currentLineNo,
                        target.displayName(),
                        path.getFileName().toString(),
                        detectedLevel,
                        detectTimestamp(line),
                        line
                ));
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("Failed to read log file: " + path, exception);
        }

        return matchedLines;
    }

    private String detectLevel(String line) {
        Matcher matcher = LEVEL_PATTERN.matcher(line);
        if (matcher.find()) {
            return matcher.group(1).toUpperCase(Locale.ROOT);
        }
        return "INFO";
    }

    private String detectTimestamp(String line) {
        Matcher matcher = TIMESTAMP_PATTERN.matcher(line);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return "";
    }

    private Optional<LocalDateTime> parseSortableTime(String timestamp) {
        if (!StringUtils.hasText(timestamp)) {
            return Optional.empty();
        }

        String normalized = timestamp.trim().replace('T', ' ').replace(',', '.');
        try {
            if (normalized.length() == 8) {
                return Optional.of(LocalDateTime.of(LocalDateTime.now().toLocalDate(),
                        java.time.LocalTime.parse(normalized, TIME_ONLY_FORMATTER)));
            }
            if (normalized.length() > 19) {
                return Optional.of(LocalDateTime.parse(normalized, LOCAL_MILLIS_FORMATTER));
            }
            return Optional.of(LocalDateTime.parse(normalized, LOCAL_SECOND_FORMATTER));
        } catch (DateTimeParseException exception) {
            return Optional.empty();
        }
    }

    private LogLineDto toDto(MatchedLogLine matchedLogLine) {
        String source = matchedLogLine.displayName() + " / " + matchedLogLine.fileName();
        String id = matchedLogLine.fileName() + "-" + matchedLogLine.lineNo() + "-" + matchedLogLine.sequence();
        return new LogLineDto(
                id,
                source,
                matchedLogLine.level(),
                matchedLogLine.timestamp(),
                matchedLogLine.lineNo(),
                matchedLogLine.content()
        );
    }

    private MatchedLogLine toChatHistoryLogLine(ChatHistoryRow row, boolean showIp) {
        String userName = StringUtils.hasText(row.userName()) ? row.userName().trim() : "匿名用户";
        String senderId = StringUtils.hasText(row.senderId()) ? row.senderId().trim() : "-";
        String content = "[chat-history] "
                + userName
                + " (senderId: "
                + senderId
                + ", room: "
                + row.roomCode()
                + ") "
                + row.content();

        return new MatchedLogLine(
                row.id(),
                row.id(),
                CHAT_HISTORY_DISPLAY_NAME,
                CHAT_HISTORY_SOURCE_FILE,
                "INFO",
                showIp ? row.sendTime() : GuestLogView.hideAddresses(row.sendTime()),
                showIp ? content : GuestLogView.hideAddresses(content)
        );
    }

    private record ServiceFileTarget(String serviceKey, String displayName, Path path) {
    }

    private record ChatHistoryRow(long id,
                                  String roomCode,
                                  String senderId,
                                  String userName,
                                  String content,
                                  String sendTime) {
    }

    private record MatchedLogLine(long sequence,
                                  long lineNo,
                                  String displayName,
                                  String fileName,
                                  String level,
                                  String timestamp,
                                  String content) {
        private MatchedLogLine {
            Objects.requireNonNull(displayName);
            Objects.requireNonNull(fileName);
            Objects.requireNonNull(level);
            Objects.requireNonNull(timestamp);
            Objects.requireNonNull(content);
        }
    }
}
