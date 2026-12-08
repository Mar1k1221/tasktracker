package com.example.tasktracker.dto;

import java.time.Instant;

public class UpdateTaskDueDateRequest {

    private Instant dueAt;

    public Instant getDueAt() {
        return dueAt;
    }

    public  void setDueAt(Instant dueAt){
        this.dueAt=dueAt;
    }
}
