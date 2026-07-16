package com.siyesummer.linuxserver.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebCorsConfig implements WebMvcConfigurer {

    private final LogQueryProperties logQueryProperties;

    public WebCorsConfig(LogQueryProperties logQueryProperties) {
        this.logQueryProperties = logQueryProperties;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns(logQueryProperties.getAllowedOrigins().toArray(String[]::new))
                .allowedMethods("GET", "POST", "OPTIONS")
                .allowCredentials(false)
                .maxAge(3600);
    }
}
