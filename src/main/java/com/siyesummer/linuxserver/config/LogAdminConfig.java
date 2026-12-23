package com.siyesummer.linuxserver.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;

@Configuration(proxyBeanMethods = false)
public class LogAdminConfig implements WebMvcConfigurer, HandlerInterceptor {
    public static final String SHOW_IP = "logAdminShowIp";
    private final byte[] expected;

    public LogAdminConfig(@Value("${LOG_ADMIN_TOKEN:}") String token) {
        expected = !token.isBlank()
                ? ("Bearer " + token.strip()).getBytes(StandardCharsets.UTF_8) : null;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/logs/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (CorsUtils.isPreFlightRequest(request)) return true;
        response.setHeader("Cache-Control", "no-store");
        var headers = Collections.list(request.getHeaders("Authorization"));
        if (headers.isEmpty()) {
            request.setAttribute(SHOW_IP, false);
            return true;
        }
        if (expected == null) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return false;
        }
        if (headers.size() != 1 || !MessageDigest.isEqual(expected, headers.getFirst().getBytes(StandardCharsets.UTF_8))) {
            response.setHeader("WWW-Authenticate", "Bearer");
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }
        request.setAttribute(SHOW_IP, true);
        return true;
    }
}
