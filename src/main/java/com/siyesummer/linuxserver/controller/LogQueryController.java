package com.siyesummer.linuxserver.controller;

import com.siyesummer.linuxserver.dto.ApiResponse;
import com.siyesummer.linuxserver.dto.LogQueryRequest;
import com.siyesummer.linuxserver.dto.LogQueryResponse;
import com.siyesummer.linuxserver.service.LogQueryService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/logs")
public class LogQueryController {

    private final LogQueryService logQueryService;

    public LogQueryController(LogQueryService logQueryService) {
        this.logQueryService = logQueryService;
    }

    @GetMapping("/query")
    public ApiResponse<LogQueryResponse> query(@Validated @ModelAttribute LogQueryRequest request) {
        return ApiResponse.ok(logQueryService.query(request));
    }
}
