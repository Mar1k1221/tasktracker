package com.example.tasktracker.controller;

import com.example.tasktracker.dto.*;
import com.example.tasktracker.model.Task;
import com.example.tasktracker.model.TaskPriority;
import com.example.tasktracker.model.TaskStatus;
import com.example.tasktracker.service.TaskService;

import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;


import com.example.tasktracker.exception.StaleTaskException;

@RestController
@RequestMapping("/api/tasks")
public class TaskController {

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    @GetMapping("/statistics")
    public TaskStatisticsResponse statisticsResponse(
            @AuthenticationPrincipal Jwt jwt) {

        return taskService.getStatistics(jwt.getSubject());
    }

    // Получение задачи по ID с ETag
    @GetMapping("/{id}")
    public ResponseEntity<TaskResponse> findById(
            @PathVariable Long id,
            @AuthenticationPrincipal Jwt jwt) {

        Task task = taskService.findById(id, jwt.getSubject());

        return ResponseEntity.ok()
                .eTag(String.valueOf(task.getVersion()))
                .body(new TaskResponse(task));
    }

    // Получение списка задач
    @GetMapping
    public List<TaskResponse> findByAll(
            @RequestParam(required = false) TaskStatus status,
            @RequestParam(required = false) TaskPriority priority,
            @AuthenticationPrincipal Jwt jwt) {

        List<Task> list = taskService.findByAll(
                status,
                priority,
                jwt.getSubject()
        );

        List<TaskResponse> list2 = new ArrayList<>();

        for (Task task : list) {
            list2.add(new TaskResponse(task));
        }

        return list2;
    }

    // Создание задачи
    @PostMapping
    public ResponseEntity<TaskResponse> save(
            @RequestBody @Valid CreateTaskRequest createTaskRequest,
            @AuthenticationPrincipal Jwt jwt) {

        Task task = taskService.save(
                createTaskRequest,
                jwt.getSubject()
        );

        TaskResponse taskResponse = new TaskResponse(task);

        java.net.URI location =
                java.net.URI.create("/api/tasks/" + task.getId());

        return ResponseEntity
                .created(location)
                .body(taskResponse);
    }

    // Изменение статуса
    @PatchMapping("/{id}/status")
    public ResponseEntity<TaskResponse> newStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateTaskStatusRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false)
            String ifMatch,
            @AuthenticationPrincipal Jwt jwt) {

        Task task = taskService.newStatus(
                id,
                request,
                parseVersion(ifMatch),
                jwt.getSubject()
        );

        return ResponseEntity.ok()
                .eTag(String.valueOf(task.getVersion()))
                .body(new TaskResponse(task));
    }

    // Изменение приоритета
    @PatchMapping("/{id}/priority")
    public ResponseEntity<TaskResponse> changePriority(
            @PathVariable Long id,
            @Valid @RequestBody UpdateTaskPriorityRequest priority,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false)
            String ifMatch,
            @AuthenticationPrincipal Jwt jwt) {

        Task task = taskService.newPriority(
                id,
                priority.getPriority(),
                parseVersion(ifMatch),
                jwt.getSubject()
        );

        return ResponseEntity.ok()
                .eTag(String.valueOf(task.getVersion()))
                .body(new TaskResponse(task));
    }
    // Добавление тега
    @PostMapping("/{id}/tags")
    @ResponseStatus(HttpStatus.CREATED)
    public TaskResponse addTags(
            @PathVariable Long id,
            @RequestBody @Valid AddTagRequest tag,
            @AuthenticationPrincipal Jwt jwt) {

        Task task = taskService.addTags(
                id,
                tag.getTag(),
                jwt.getSubject()
        );

        return new TaskResponse(task);
    }

    // Удаление задачи
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable Long id,
            @AuthenticationPrincipal Jwt jwt) {

        taskService.delete(id, jwt.getSubject());

        return ResponseEntity.status(204).build();
    }

    // Обновление задачи
    @PutMapping("/{id}/update")
    public TaskResponse update(
            @PathVariable Long id,
            @RequestBody @Valid UpdateTaskRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        Task task = taskService.update(
                id,
                request,
                jwt.getSubject()
        );

        return new TaskResponse(task);
    }
    private Long parseVersion(String ifMatch) {

        if (ifMatch == null) {
            return null;
        }

        String version = ifMatch.trim();

        if (version.startsWith("\"") && version.endsWith("\"")
                && version.length() >= 2) {
            version = version.substring(1, version.length() - 1);
        }

        try {
            return Long.parseLong(version);
        } catch (NumberFormatException exception) {
            throw new StaleTaskException();
        }
    }
    @PatchMapping("/{id}/due")
    public ResponseEntity<TaskResponse> updateDueDate(@PathVariable Long id,@RequestBody UpdateTaskDueDateRequest request, @AuthenticationPrincipal Jwt jwt){
        Task task = taskService.updateDueDate(id,request,jwt.getSubject());
        return ResponseEntity.ok()
                .eTag(String.valueOf(task.getVersion()))
                .body(new TaskResponse(task));
    }
}