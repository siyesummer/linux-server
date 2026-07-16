package com.siyesummer.linuxserver.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.chat-storage")
public class ChatStorageProperties {

    private String defaultRoomCode = "public-room";

    private int defaultPageSize = 10;

    private int maxPageSize = 50;

    public String getDefaultRoomCode() {
        return defaultRoomCode;
    }

    public void setDefaultRoomCode(String defaultRoomCode) {
        this.defaultRoomCode = defaultRoomCode;
    }

    public int getDefaultPageSize() {
        return defaultPageSize;
    }

    public void setDefaultPageSize(int defaultPageSize) {
        this.defaultPageSize = defaultPageSize;
    }

    public int getMaxPageSize() {
        return maxPageSize;
    }

    public void setMaxPageSize(int maxPageSize) {
        this.maxPageSize = maxPageSize;
    }
}
