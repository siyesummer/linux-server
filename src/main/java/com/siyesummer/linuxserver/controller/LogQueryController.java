package com.siyesummer.linuxserver.controller;

import com.siyesummer.linuxserver.config.LogAdminConfig;
import com.siyesummer.linuxserver.dto.ApiResponse;
import com.siyesummer.linuxserver.dto.LogQueryRequest;
import com.siyesummer.linuxserver.dto.LogQueryResponse;
import com.siyesummer.linuxserver.service.LogQueryService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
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
    public ApiResponse<LogQueryResponse> query(@Validated @ModelAttribute LogQueryRequest request,
            @RequestAttribute(LogAdminConfig.SHOW_IP) boolean showIp) {
        return ApiResponse.ok(logQueryService.query(request, showIp));
    }

    // Keep sensitive filters out of browser URLs and reverse proxy access logs.
    @PostMapping("/query")
    public ApiResponse<LogQueryResponse> queryBody(@Validated @RequestBody LogQueryRequest request,
            @RequestAttribute(LogAdminConfig.SHOW_IP) boolean showIp) {
        return ApiResponse.ok(logQueryService.query(request, showIp));
    }
}
