package com.siyesummer.linuxserver.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public class LogQueryRequest {

    private String service = "all";

    private String keyword;

    private String level;

    @Min(1)
    private Integer page = 1;

    @Min(1)
    @Max(500)
    private Integer pageSize = 10;

    public String getService() {
        return service;
    }

    public void setService(String service) {
        this.service = service;
    }

    public String getKeyword() {
        return keyword;
    }

    public void setKeyword(String keyword) {
        this.keyword = keyword;
    }

    public String getLevel() {
        return level;
    }

    public void setLevel(String level) {
        this.level = level;
    }

    public Integer getPage() {
        return page;
    }

    public void setPage(Integer page) {
        this.page = page;
    }

    public Integer getPageSize() {
        return pageSize;
    }

    public void setPageSize(Integer pageSize) {
        this.pageSize = pageSize;
    }
}