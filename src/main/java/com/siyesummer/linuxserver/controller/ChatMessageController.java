package com.siyesummer.linuxserver.controller;

import com.siyesummer.linuxserver.dto.ApiResponse;
import com.siyesummer.linuxserver.dto.ChatHistoryQueryRequest;
import com.siyesummer.linuxserver.dto.ChatHistoryResponse;
import com.siyesummer.linuxserver.dto.ChatMessageCreateRequest;
import com.siyesummer.linuxserver.dto.ChatMessageDto;
import com.siyesummer.linuxserver.service.ChatMessageService;
import com.siyesummer.linuxserver.util.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/chat/messages")
public class ChatMessageController {

    private final ChatMessageService chatMessageService;

    public ChatMessageController(ChatMessageService chatMessageService) {
        this.chatMessageService = chatMessageService;
    }

    @GetMapping
    public ApiResponse<ChatHistoryResponse> listMessages(@Valid ChatHistoryQueryRequest request,
                                                         HttpServletRequest httpRequest) {
        return ApiResponse.ok(chatMessageService.queryMessages(request, ClientIpResolver.resolve(httpRequest)));
    }

    @PostMapping
    public ApiResponse<ChatMessageDto> saveMessage(@Valid @RequestBody ChatMessageCreateRequest request,
                                                   HttpServletRequest httpRequest) {
        return ApiResponse.ok(chatMessageService.saveMessage(request, ClientIpResolver.resolve(httpRequest)));
    }
}
