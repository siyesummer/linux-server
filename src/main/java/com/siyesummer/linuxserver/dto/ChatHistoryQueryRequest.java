package com.siyesummer.linuxserver.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public class ChatHistoryQueryRequest {

    private String roomCode = "public-room";

    @Min(1)
    @Max(50)
    private Integer pageSize = 10;

    @Min(1)
    private Long beforeId;

    public String getRoomCode() {
        return roomCode;
    }

    public void setRoomCode(String roomCode) {
        this.roomCode = roomCode;
    }

    public Integer getPageSize() {
        return pageSize;
    }

    public void setPageSize(Integer pageSize) {
        this.pageSize = pageSize;
    }

    public Long getBeforeId() {
        return beforeId;
    }

    public void setBeforeId(Long beforeId) {
        this.beforeId = beforeId;
    }
}
