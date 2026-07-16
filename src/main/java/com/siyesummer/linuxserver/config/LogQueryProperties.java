package com.siyesummer.linuxserver.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Validated
@ConfigurationProperties(prefix = "app.log-query")
public class LogQueryProperties {

    @Min(1)
    @Max(2000)
    private int maxLimit = 500;

    @Min(1)
    @Max(50)
    private int scanMultiplier = 5;

    private List<String> allowedOrigins = new ArrayList<>(List.of("*"));

    @NotNull
    @NotEmpty
    @Valid
    private Map<String, ServiceProperties> services = new LinkedHashMap<>();

    public int getMaxLimit() {
        return maxLimit;
    }

    public void setMaxLimit(int maxLimit) {
        this.maxLimit = maxLimit;
    }

    public int getScanMultiplier() {
        return scanMultiplier;
    }

    public void setScanMultiplier(int scanMultiplier) {
        this.scanMultiplier = scanMultiplier;
    }

    public List<String> getAllowedOrigins() {
        return allowedOrigins;
    }

    public void setAllowedOrigins(List<String> allowedOrigins) {
        this.allowedOrigins = allowedOrigins;
    }

    public Map<String, ServiceProperties> getServices() {
        return services;
    }

    public void setServices(Map<String, ServiceProperties> services) {
        this.services = services;
    }

    public static class ServiceProperties {

        private String displayName;

        @NotEmpty
        private List<String> files = new ArrayList<>();

        public String getDisplayName() {
            return displayName;
        }

        public void setDisplayName(String displayName) {
            this.displayName = displayName;
        }

        public List<String> getFiles() {
            return files;
        }

        public void setFiles(List<String> files) {
            this.files = files;
        }
    }
}
