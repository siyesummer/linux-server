package com.siyesummer.linuxserver.service;

import com.siyesummer.linuxserver.config.ChatStorageProperties;
import com.siyesummer.linuxserver.config.LogQueryProperties;
import com.siyesummer.linuxserver.dto.LogQueryRequest;
import com.siyesummer.linuxserver.dto.LogQueryResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogQueryServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldHideRoutineMusicEventsAndSearchOnlySanitizedFields() throws IOException {
        Path music = tempDir.resolve("music-api.log");
        String prefix = "[2026-12-23 18:31:36.290] [INFO] [music-api] ";
        Files.writeString(music, String.join("\n",
                prefix + "[bootstrap] initializing",
                prefix + "[startup] service started",
                prefix + "[http] OPTIONS /search 204 1ms",
                prefix + "[http] GET /robots.txt 404 1ms",
                prefix + "[http] HEAD /favicon.ico 304 1ms",
                prefix + "[http] GET /sitemap.xml 404 1ms",
                prefix + "[http] GET /qrlogin.html 200 2ms",
                prefix + "[http] GET /audio_match_demo/afp.js.map 404 1ms",
                prefix + "[http] GET /audio_match_demo/afp.js 200 1ms",
                prefix + "[http] GET /config.json 404 1ms",
                prefix + "[http] GET /config.json 200 1ms",
                prefix + "[http] GET /unknown 404 1ms",
                prefix + "[http] GET /robots.txt 500 2ms",
                prefix + "[http] OPTIONS /search 403 3ms",
                prefix + "[http] GET /search?cookie=privateValue 200 42ms",
                prefix + "[http] POST /?key=privateValue 200 8ms",
                prefix.replace("[INFO]", "[ERROR]") + "[bootstrap] failed",
                prefix.replace("[INFO]", "[ERROR]") + "[legacy] [ERR] /?key=privateValue { body: {} }"));
        LogQueryService service = new LogQueryService(buildProperties(music, tempDir.resolve("socket.log")));
        LogQueryRequest request = new LogQueryRequest();
        request.setService("music-api");
        LogQueryResponse response = service.query(request);
        assertEquals(8, response.total());
        assertTrue(response.records().stream().anyMatch(record -> record.content().contains("/config.json 200")));
        assertTrue(response.records().stream().noneMatch(record -> record.content().contains("privateValue")));
        assertTrue(response.records().stream().anyMatch(record -> record.content().contains("/search?[redacted] 200 42ms")));
        request.setService("all");
        request.setKeyword("privateValue");
        assertEquals(0, service.query(request).total());
        request.setKeyword("bootstrap");
        assertEquals(1, service.query(request).total());
    }

    @Test
    void shouldHideMusicProbeMissesBeforeSearchAndPaginationForBothViews() throws IOException {
        Path music = tempDir.resolve("music-api.log");
        Path socket = tempDir.resolve("socket.log");
        String http = "[2026-11-19 10:36:50.614] [INFO] [music-api] [http] ";
        var lines = new ArrayList<String>();
        lines.add(http + "GET /search?keywords=test.php 404 1ms");
        for (String path : List.of("/config.php.save", "/src/.env", "/portal/.env", "/.env.dev",
                "/.aws/credentials", "/test/.env", "/.env.development", "/env", "/config.php.bak", "/test.php",
                "/deep/app/%2EENV.local?x=1", "/app_dev.php/_profiler/phpinfo", "/backup/.git/config",
                "/audio_match_demo/this.program", "/graphql", "/settings", "/api/v1/settings/public",
                "/swagger/v1/swagger.json", "/v3/api-docs/swagger-config", "/assets/config.json",
                "/sw.js", "/favicon.png", "/backup.sql", "/server.js", "/search-other", "/unknown",
                "/user/.env", "/user/%2EENV.dev", "/song/config.php.bak", "/user/.git/config")) {
            lines.add(http + "GET " + path + " 404 0ms");
        }
        lines.add(http + "HEAD /nested/.ENV.production 404 1ms {\"via\":\"edge\"}");
        lines.add(http.replace("50.614", "51.000") + "GET /song/detail 404 3ms");
        Files.write(music, lines);
        Files.writeString(socket, http + "GET /src/.env 404 1ms");

        var service = new LogQueryService(buildProperties(music, socket));
        var request = new LogQueryRequest();
        request.setPageSize(1);
        for (boolean admin : List.of(false, true)) {
            request.setService("music-api");
            request.setKeyword(null);
            request.setPage(1);
            var first = service.query(request, admin);
            assertEquals(2, first.total());
            assertEquals(lines.size(), first.records().getFirst().lineNo());
            request.setPage(2);
            var second = service.query(request, admin);
            assertEquals(1, second.records().getFirst().lineNo());
            assertTrue(second.records().getFirst().content().contains("test.php"));
            request.setPage(1);
            request.setService("all");
            request.setKeyword("/src/.env");
            var matches = service.query(request, admin);
            assertEquals(1, matches.total());
            assertTrue(matches.records().getFirst().source().startsWith("socket /"));
        }
        assertEquals(lines, Files.readAllLines(music));
    }

    @Test
    void shouldKeepUnexpectedProbeResponsesAndDiagnosticEvents() {
        String http = "[2026-11-19 10:36:50.614] [INFO] [music-api] [http] ";
        for (String message : List.of("GET /src/.env 200", "GET /config.php.save 500", "HEAD /env 403",
                "GET /search 404", "GET / 404", "GET /song/new 404", "GET /daily_signin 404", "HEAD /setting 404",
                "GET /personal_fm 404", "GET /fm_trash 404", "GET /digitalAlbum/ordering 404", "GET /%73earch 404",
                "GET /user/playlist 404", "GET /register 404", "GET /bad%zz 404", "POST /env 404")) {
            String line = http + message + " 1ms";
            assertEquals(line, LogDisplayPolicy.visibleLine("music-api", line));
        }
        for (String level : List.of("WARN", "ERROR")) {
            String line = http.replace("INFO", level) + "GET /test.php 404 1ms";
            assertEquals(line, LogDisplayPolicy.visibleLine("music-api", line));
        }
    }

    @Test
    void adminCanFilterOldAndNewAccessDetailsWithoutRawCredentials() throws IOException {
        Path music = tempDir.resolve("music-api.log");
        Path socket = tempDir.resolve("socket.log");
        String prefix = "[2026-12-23 18:31:36.290] [INFO] ";
        Files.writeString(music, String.join("\n",
                prefix + "[music-api] [http] GET /?keywords=%E6%99%B4%E5%A4%A9&limit=20&cookie=secret&key=secret 200 8ms",
                prefix + "[music-api] [http] GET /login?keywords=secret&phone=secret&password=secret&id=%GG 403 3ms",
                prefix + "[music-api] [http] GET /search 200 5ms {\"clientIp\":\"203.0.113.10\",\"params\":{\"keywords\":\"晴天\"}}"));
        String connect = prefix + "[socket] [connect] socket.io client connected ";
        Files.writeString(socket, String.join("\n",
                connect + "{\"socketId\":\"secret\",\"clientIp\":\"203.0.113.10\",\"transport\":\"websocket\"}",
                connect + "{\"via\":\"edge\",\"clientIp\":\"203.0.113.10\",\"site\":\"https://music.siyes.cn\"}"));
        LogQueryService service = new LogQueryService(buildProperties(music, socket));
        LogQueryRequest request = new LogQueryRequest();
        request.setService("all");
        request.setLevel("INFO");
        request.setKeyword("secret");
        assertEquals(0, service.query(request).total());
        request.setKeyword("晴天");
        assertEquals(2, service.query(request).total());
        request.setKeyword("203.0.113.10");
        assertEquals(3, service.query(request, true).total());
        request.setService("socket");
        assertEquals(2, service.query(request, true).total());
        request.setKeyword("legacy");
        assertEquals(1, service.query(request).total());
    }

    @Test
    void guestCannotSearchHiddenAddressesInFileLogs() throws IOException {
        Path music = tempDir.resolve("music-api.log");
        Path socket = tempDir.resolve("socket.log");
        String prefix = "[2026-12-23 18:31:36.290] [INFO] ";
        Files.writeString(music, String.join("\n",
                prefix + "[music-api] [http] GET /search 200 5ms {\"clientIp\":\"203.0.113.10\",\"params\":{\"keywords\":\"晴天\"}}",
                "error from [2001:db8::abcd]:8080 and ::ffff:192.0.2.7"));
        Files.writeString(socket, String.join("\n",
                prefix + "[socket] [connect] socket.io client connected {\"clientIp\":\"2001:db8::88\",\"transport\":\"websocket\"}",
                prefix + "[socket] [connect] socket.io client connected {\"clientIp\":\"unverified\",\"socketId\":\"secret\"}"));
        var service = new LogQueryService(buildProperties(music, socket));
        var request = new LogQueryRequest();
        request.setService("all");
        var guest = service.query(request);
        assertFalse(guest.ipVisible());
        assertEquals(4, guest.total());
        assertTrue(guest.records().stream().noneMatch(row -> row.content().contains("clientIp")));
        for (String key : List.of("203.0.113", "db8", "192.0.2", "unverified")) {
            request.setKeyword(key);
            assertEquals(0, service.query(request).total());
            assertTrue(service.query(request, true).total() > 0);
        }
        for (String key : List.of("晴天", "websocket")) {
            request.setKeyword(key);
            assertEquals(1, service.query(request).total());
        }
    }

    @Test
    void shouldKeepTransportErrorsAndTimeoutsWithoutRoutineSocketChatter() throws IOException {
        Path socket = tempDir.resolve("socket.log");
        String prefix = "[2026-12-23 18:31:36.290] [INFO] [socket] ";
        String disconnect = prefix.replace("[INFO]", "[WARN]") +
                "[disconnect] socket disconnected {\"socketId\":\"example\",\"reason\":\"%s\"}";
        Files.writeString(socket, String.join("\n",
                prefix + "[connect] socket.io client connected",
                prefix + "[linkStart] received linkStart event",
                prefix + "[clientMsg] received client message",
                disconnect.formatted("transport close"),
                disconnect.formatted("client namespace disconnect"),
                disconnect.formatted("ping timeout"),
                disconnect.formatted("transport error"),
                prefix.replace("[INFO]", "[ERROR]") + "[socketError] error"));
        LogQueryService service = new LogQueryService(buildProperties(tempDir.resolve("music-api.log"), socket));
        LogQueryRequest request = new LogQueryRequest();
        for (String key : List.of("socket", "all")) {
            request.setService(key);
            request.setLevel(null);
            assertEquals(4, service.query(request).total());
            request.setLevel("INFO");
            assertEquals(1, service.query(request).total());
            request.setLevel("WARN");
            assertEquals(2, service.query(request).total());
        }
    }

    @Test
    void shouldExcludeLegacyMusicProbesBeforeCountingFilteringAndPaging() throws IOException {
        Path musicLog = tempDir.resolve("music-api.log");
        Path socketLog = tempDir.resolve("socket.log");
        String probe = "[2026-12-23 17:30:49.199] [INFO] [music-api] [http] GET / 200 1ms";
        String publicVisit = probe + " {\"healthCheck\":false}";
        Files.writeString(musicLog, String.join("\n",
                probe,
                "[2026-12-23 17:30:50.000] [INFO] [music-api] [http] GET / 503 1ms",
                probe.replace("1ms", "100ms"),
                publicVisit,
                "[2026-12-23 17:30:51.000] [INFO] [music-api] [http] GET /?id=1 200 1ms",
                "[2026-12-23 17:30:52.000] [INFO] [music-api] [http] POST / 200 1ms",
                "[2026-12-23 17:30:53.000] [INFO] [music-api] [http] GET /search 200 1ms",
                probe.replace("[INFO]", "[WARN]")));
        Files.writeString(socketLog, probe);

        LogQueryService service = new LogQueryService(buildProperties(musicLog, socketLog));
        LogQueryRequest request = new LogQueryRequest();
        request.setService("music-api");
        request.setPageSize(2);
        request.setPage(2);
        LogQueryResponse page = service.query(request);
        assertEquals(6, page.total());
        assertTrue(page.truncated());
        assertEquals(5, page.records().getFirst().lineNo());
        assertEquals(2, page.records().getLast().lineNo());

        request.setPage(1);
        request.setKeyword("GET / 200");
        request.setLevel("INFO");
        LogQueryResponse filtered = service.query(request);
        assertEquals(1, filtered.total());
        assertFalse(filtered.truncated());
        assertEquals(publicVisit, filtered.records().getFirst().content());

        request.setService("all");
        LogQueryResponse all = service.query(request);
        assertEquals(2, all.total());
        assertTrue(all.records().stream().anyMatch(record -> record.source().startsWith("socket /")));
    }

    @Test
    void shouldFilterByServiceLevelAndKeyword() throws IOException {
        Path musicLog = tempDir.resolve("music-api.log");
        Path socketLog = tempDir.resolve("socket.log");

        Files.writeString(musicLog, String.join(System.lineSeparator(),
                "[2026-07-09 18:00:00] INFO music-api ready",
                "[2026-07-09 18:01:00] ERROR music-api failed to fetch playlist",
                "[2026-07-09 18:02:00] WARN music-api retrying"));
        Files.writeString(socketLog, String.join(System.lineSeparator(),
                "[2026-07-09 18:00:30] INFO socket connected",
                "[2026-07-09 18:01:30] ERROR socket room broadcast failed"));

        LogQueryService service = new LogQueryService(buildProperties(musicLog, socketLog), null, null);

        LogQueryRequest request = new LogQueryRequest();
        request.setService("music-api");
        request.setLevel("ERROR");
        request.setKeyword("playlist");
        request.setPage(1);
        request.setPageSize(10);

        LogQueryResponse response = service.query(request);

        assertEquals("music-api", response.service());
        assertEquals(1, response.total());
        assertEquals(1, response.page());
        assertEquals(10, response.pageSize());
        assertFalse(response.truncated());
        assertEquals(1, response.records().size());
        assertEquals("ERROR", response.records().getFirst().level());
        assertTrue(response.records().getFirst().content().contains("playlist"));
    }

    @Test
    void shouldMergeAllServicesAndRespectPagination() throws IOException {
        Path musicLog = tempDir.resolve("music-api.log");
        Path socketLog = tempDir.resolve("socket.log");

        Files.writeString(musicLog, String.join(System.lineSeparator(),
                "[2026-07-09 18:00:00] INFO music-api ready",
                "[2026-07-09 18:02:00] ERROR music-api failed"));
        Files.writeString(socketLog, String.join(System.lineSeparator(),
                "[2026-07-09 18:01:00] WARN socket reconnecting",
                "[2026-07-09 18:03:00] ERROR socket disconnected"));

        LogQueryService service = new LogQueryService(buildProperties(musicLog, socketLog), null, null);

        LogQueryRequest request = new LogQueryRequest();
        request.setService("all");
        request.setPage(2);
        request.setPageSize(2);

        LogQueryResponse response = service.query(request);

        assertEquals("all", response.service());
        assertEquals(4, response.total());
        assertEquals(2, response.page());
        assertEquals(2, response.pageSize());
        assertFalse(response.truncated());
        assertEquals(2, response.records().size());
        assertTrue(response.records().getFirst().timestamp().contains("18:01:00"));
        assertTrue(response.records().get(1).timestamp().contains("18:00:00"));
    }

    @Test
    void shouldQueryChatHistoryFromDatabase() throws Exception {
        Path musicLog = tempDir.resolve("music-api.log");
        Path socketLog = tempDir.resolve("socket.log");
        Files.writeString(musicLog, "");
        Files.writeString(socketLog, "");

        DriverManagerDataSource dataSource = new DriverManagerDataSource();
        dataSource.setDriverClassName("org.h2.Driver");
        dataSource.setUrl("jdbc:h2:mem:log_query_chat_" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE");
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("schema.sql"));
        }
        JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
        jdbcTemplate.update("""
                        INSERT INTO chat_message (room_code, message_id, sender_id, user_name, content, send_time, type, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                "public-room", "msg-1", "sender-1", "夏天", "第一条聊天记录", "2026-07-10 16:40:00", "USER", "2026-07-10 16:40:00");
        jdbcTemplate.update("""
                        INSERT INTO chat_message (room_code, message_id, sender_id, user_name, content, send_time, type, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                "public-room", "msg-2", "sender-2", "小夏", "第二条聊天记录", "2026-07-10 16:41:00", "USER", "2026-07-10 16:41:00");

        ChatStorageProperties chatStorageProperties = new ChatStorageProperties();
        chatStorageProperties.setDefaultRoomCode("public-room");

        LogQueryService service = new LogQueryService(
                buildProperties(musicLog, socketLog),
                jdbcTemplate,
                chatStorageProperties
        );

        LogQueryRequest request = new LogQueryRequest();
        request.setService("chat-history");
        request.setKeyword("第二条");
        request.setPage(1);
        request.setPageSize(10);

        LogQueryResponse response = service.query(request);

        assertEquals("chat-history", response.service());
        assertEquals(1, response.total());
        assertEquals("INFO", response.records().getFirst().level());
        assertTrue(response.records().getFirst().source().contains("easy-chat-history"));
        assertTrue(response.records().getFirst().content().contains("第二条聊天记录"));
        jdbcTemplate.update("UPDATE chat_message SET content = ? WHERE message_id = ?", "test 203.0.113.5", "msg-2");
        request.setKeyword("203.0.113");
        assertEquals(0, service.query(request).total());
        assertEquals(1, service.query(request, true).total());
    }

    private LogQueryProperties buildProperties(Path musicLog, Path socketLog) {
        LogQueryProperties properties = new LogQueryProperties();
        properties.setMaxLimit(500);
        properties.setScanMultiplier(5);

        LogQueryProperties.ServiceProperties musicService = new LogQueryProperties.ServiceProperties();
        musicService.setDisplayName("music-api");
        musicService.setFiles(List.of(musicLog.toString()));

        LogQueryProperties.ServiceProperties socketService = new LogQueryProperties.ServiceProperties();
        socketService.setDisplayName("socket");
        socketService.setFiles(List.of(socketLog.toString()));

        Map<String, LogQueryProperties.ServiceProperties> services = new LinkedHashMap<>();
        services.put("music-api", musicService);
        services.put("socket", socketService);
        properties.setServices(services);
        return properties;
    }
}
