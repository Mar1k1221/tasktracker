package com.example.tasktracker.dto;

import com.example.tasktracker.model.Reminder;

import java.time.Instant;

public class ReminderResponse {

    private final Long id;
    private final Long taskId;
    private final String taskTitle;
    private final Instant dueAt;
    private final Instant createdAt;

    public ReminderResponse(Reminder reminder) {
        this.id = reminder.getId();
        this.taskId = reminder.getTask().getId();
        this.taskTitle = reminder.getTask().getTitle();
        this.dueAt = reminder.getDueAt();
        this.createdAt = reminder.getCreatedAt();
    }

    public Long getId() {
        return id;
    }

    public Long getTaskId() {
        return taskId;
    }

    public String getTaskTitle() {
        return taskTitle;
    }

    public Instant getDueAt() {
        return dueAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}