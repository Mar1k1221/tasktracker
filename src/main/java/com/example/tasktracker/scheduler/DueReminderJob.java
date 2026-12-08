package com.example.tasktracker.scheduler;

import com.example.tasktracker.repository.TaskRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Component
public class DueReminderJob {

    private static final Logger log =
            LoggerFactory.getLogger(DueReminderJob.class);

    private final TaskRepository taskRepository;
    private final Clock clock;

    public DueReminderJob(TaskRepository taskRepository, Clock clock) {
        this.taskRepository = taskRepository;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.reminders.delay:1m}")
    @Transactional
    public void createDueReminders() {

        MDC.put("job", "due-reminders");

        try {
            int created = taskRepository.createDueReminders(clock.instant());

            if (created > 0) {
                log.info("Напоминаний создано: {}", created);
            }

        } finally {
            MDC.remove("job");
        }
    }
}