package com.siyesummer.linuxserver.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.siyesummer.linuxserver.config.ChatStorageProperties;
import com.siyesummer.linuxserver.dto.ChatHistoryQueryRequest;
import com.siyesummer.linuxserver.dto.ChatHistoryResponse;
import com.siyesummer.linuxserver.dto.ChatMessageCreateRequest;
import com.siyesummer.linuxserver.dto.ChatMessageDto;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatMessageServiceTest {

    private static final String CLIENT_IP = "203.0.113.10";

    @Test
    void shouldSaveAndQueryLatestMessagesWithCursorPagination() throws Exception {
        ChatMessageService service = buildService();

        for (int index = 1; index <= 12; index++) {
            ChatMessageCreateRequest request = new ChatMessageCreateRequest();
            request.setRoomCode("public-room");
            request.setMessageId("message-" + index);
            request.setSenderId("user-" + index);
            request.setUserName("用户" + index);
            request.setContent("内容-" + index);
            request.setSendTime("2026-07-10 10:00:" + String.format("%02d", index));
            service.saveMessage(request, "203.0.113." + index);
        }

        ChatHistoryQueryRequest firstPageRequest = new ChatHistoryQueryRequest();
        firstPageRequest.setRoomCode("public-room");
        firstPageRequest.setPageSize(10);
        ChatHistoryResponse firstPage = service.queryMessages(firstPageRequest, "203.0.113.12");

        assertEquals(12, firstPage.total());
        assertEquals(10, firstPage.records().size());
        assertTrue(firstPage.hasMore());
        assertEquals("内容-3", firstPage.records().getFirst().content());
        assertEquals("内容-12", firstPage.records().getLast().content());
        assertFalse(firstPage.records().getFirst().isSelf());
        assertTrue(firstPage.records().getLast().isSelf());
        assertNotNull(firstPage.nextBeforeId());

        ChatHistoryQueryRequest secondPageRequest = new ChatHistoryQueryRequest();
        secondPageRequest.setRoomCode("public-room");
        secondPageRequest.setPageSize(10);
        secondPageRequest.setBeforeId(firstPage.nextBeforeId());
        ChatHistoryResponse secondPage = service.queryMessages(secondPageRequest, "203.0.113.12");

        assertEquals(2, secondPage.records().size());
        assertFalse(secondPage.hasMore());
        assertEquals("内容-1", secondPage.records().getFirst().content());
        assertEquals("内容-2", secondPage.records().getLast().content());
    }

    @Test
    void shouldDeduplicateByRoomCodeAndMessageId() throws Exception {
        ChatMessageService service = buildService();

        ChatMessageCreateRequest request = new ChatMessageCreateRequest();
        request.setRoomCode("public-room");
        request.setMessageId("fixed-message-id");
        request.setSenderId("user-a");
        request.setContent("hello");

        ChatMessageDto firstSave = service.saveMessage(request, CLIENT_IP);
        ChatMessageDto secondSave = service.saveMessage(request, CLIENT_IP);

        assertEquals(firstSave.id(), secondSave.id());
        assertEquals(1, service.queryMessages(new ChatHistoryQueryRequest(), CLIENT_IP).total());
    }

    @Test
    void shouldDeduplicateConcurrentSavesByRoomCodeAndMessageId() throws Exception {
        ChatMessageService service = buildService();
        ChatMessageCreateRequest request = new ChatMessageCreateRequest();
        request.setRoomCode("public-room");
        request.setMessageId("concurrent-message-id");
        request.setSenderId("user-a");
        request.setContent("hello concurrently");

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Future<ChatMessageDto> first = executor.submit(() -> {
                ready.countDown();
                start.await();
                return service.saveMessage(request, CLIENT_IP);
            });
            Future<ChatMessageDto> second = executor.submit(() -> {
                ready.countDown();
                start.await();
                return service.saveMessage(request, CLIENT_IP);
            });

            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();

            assertEquals(first.get(5, TimeUnit.SECONDS).id(), second.get(5, TimeUnit.SECONDS).id());
            assertEquals(1, service.queryMessages(new ChatHistoryQueryRequest(), CLIENT_IP).total());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void shouldTreatChangedSenderIdAsSameSenderWhenClientIpMatches() throws Exception {
        ChatMessageService service = buildService();

        ChatMessageCreateRequest firstRequest = new ChatMessageCreateRequest();
        firstRequest.setMessageId("same-ip-message-1");
        firstRequest.setSenderId("old-sender-id");
        firstRequest.setContent("first message");
        service.saveMessage(firstRequest, CLIENT_IP);

        ChatMessageCreateRequest secondRequest = new ChatMessageCreateRequest();
        secondRequest.setMessageId("same-ip-message-2");
        secondRequest.setSenderId("new-sender-id");
        secondRequest.setContent("second message");
        service.saveMessage(secondRequest, CLIENT_IP);

        ChatHistoryResponse sameIpHistory = service.queryMessages(new ChatHistoryQueryRequest(), CLIENT_IP);
        assertEquals(2, sameIpHistory.records().size());
        assertTrue(sameIpHistory.records().stream().allMatch(ChatMessageDto::isSelf));

        ChatHistoryResponse otherIpHistory = service.queryMessages(
                new ChatHistoryQueryRequest(),
                "203.0.113.99"
        );
        assertTrue(otherIpHistory.records().stream().noneMatch(ChatMessageDto::isSelf));
    }

    @Test
    void shouldSerializeIsSelfWithExpectedJsonPropertyName() throws Exception {
        ChatMessageDto message = new ChatMessageDto(
                1L,
                "public-room",
                "message-id",
                "sender-id",
                "user",
                "content",
                "2026-07-14 20:00:00",
                "USER",
                true
        );

        String json = new ObjectMapper().writeValueAsString(message);
        assertTrue(json.contains("\"isSelf\":true"));
    }

    private ChatMessageService buildService() throws Exception {
        DriverManagerDataSource dataSource = new DriverManagerDataSource();
        dataSource.setDriverClassName("org.h2.Driver");
        dataSource.setUrl("jdbc:h2:mem:chat_test_" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE");

        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("schema.sql"));
        }

        ChatStorageProperties properties = new ChatStorageProperties();
        properties.setDefaultRoomCode("public-room");
        properties.setDefaultPageSize(10);
        properties.setMaxPageSize(50);

        return new ChatMessageService(new JdbcTemplate(dataSource), properties);
    }
}
