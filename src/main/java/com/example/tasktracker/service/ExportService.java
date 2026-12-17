package com.example.tasktracker.service;

import com.example.tasktracker.dto.ExportResponse;
import com.example.tasktracker.export.CsvWriter;
import com.example.tasktracker.export.Export;
import com.example.tasktracker.export.ExportRequested;
import com.example.tasktracker.export.ExportStatus;
import com.example.tasktracker.model.AppUser;
import com.example.tasktracker.model.Task;
import com.example.tasktracker.repository.ExportRepository;
import com.example.tasktracker.repository.TaskRepository;
import com.example.tasktracker.repository.UserRepository;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.util.List;
import com.example.tasktracker.export.ExportStatus;

@Service
public class ExportService {

    private final ExportRepository exportRepository;
    private final UserRepository userRepository;
    private final TaskRepository taskRepository;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final CsvWriter csvWriter;

    public ExportService(
            ExportRepository exportRepository,
            UserRepository userRepository,
            TaskRepository taskRepository,
            ApplicationEventPublisher events,
            Clock clock,
            CsvWriter csvWriter
    ) {
        this.exportRepository = exportRepository;
        this.userRepository = userRepository;
        this.taskRepository = taskRepository;
        this.events = events;
        this.clock = clock;
        this.csvWriter = csvWriter;
    }

    @Transactional
    public ExportResponse request(String username) {

        AppUser owner = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Пользователь не найден"
                ));

        Export export = exportRepository.saveAndFlush(
                new Export(owner, clock.instant())
        );

        events.publishEvent(
                new ExportRequested(export.getId())
        );

        return new ExportResponse(export);
    }

    @Transactional
    public void markRunning(Long exportId) {

        Export export = exportRepository.findById(exportId)
                .orElseThrow(() ->
                        new IllegalStateException("Выгрузка не найдена"));

        export.setStatus(ExportStatus.RUNNING);
    }

    @Transactional
    public void run(Long exportId) {

        Export export = exportRepository.findById(exportId)
                .orElseThrow(() ->
                        new IllegalStateException("Выгрузка не найдена"));

        List<Task> tasks = taskRepository.findByOwner_Username(
                export.getOwner().getUsername()
        );

        String csv = csvWriter.write(tasks);

        export.setCsvContent(csv);
        export.setCompletedAt(clock.instant());
        export.setStatus(ExportStatus.DONE);
    }

    @Transactional
    public void fail(Long exportId) {

        Export export = exportRepository.findById(exportId)
                .orElseThrow(() ->
                        new IllegalStateException("Выгрузка не найдена"));

        export.setStatus(ExportStatus.FAILED);
        export.setCompletedAt(clock.instant());
    }
    @Transactional(readOnly = true)
    public ExportResponse getStatus(Long id, String username) {

        Export export = exportRepository
                .findByIdAndOwner_Username(id, username)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Выгрузка не найдена"
                ));

        return new ExportResponse(export);
    }

    @Transactional(readOnly = true)
    public String getFile(Long id, String username) {

        Export export = exportRepository
                .findByIdAndOwner_Username(id, username)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Выгрузка не найдена"
                ));

        if (export.getStatus() != ExportStatus.DONE) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "EXPORT_NOT_READY"
            );
        }

        return export.getCsvContent();
    }
}