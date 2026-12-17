package com.example.tasktracker.dto;

import com.example.tasktracker.export.Export;
import com.example.tasktracker.export.ExportStatus;

import java.time.Instant;

public class ExportResponse {

    private final Long id;
    private final ExportStatus status;
    private final Instant createdAt;
    private final Instant completedAt;

    public ExportResponse(Export export) {
        this.id = export.getId();
        this.status = export.getStatus();
        this.createdAt = export.getCreatedAt();
        this.completedAt = export.getCompletedAt();
    }

    public Long getId() {
        return id;
    }

    public ExportStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}