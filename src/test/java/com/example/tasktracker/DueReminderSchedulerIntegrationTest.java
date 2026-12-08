package com.example.tasktracker;

import com.example.tasktracker.model.AppUser;
import com.example.tasktracker.model.Task;
import com.example.tasktracker.model.TaskPriority;
import com.example.tasktracker.model.TaskStatus;
import com.example.tasktracker.repository.TaskRepository;
import com.example.tasktracker.repository.UserRepository;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;
import java.time.Duration;
import java.util.HashSet;
import java.util.UUID;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@Testcontainers
@Tag("integration")
@TestPropertySource(properties = {
        "security.jwt.secret=0123456789abcdef0123456789abcdef",
        "app.scheduling.enabled=true",
        "app.reminders.delay=300ms"
})
class DueReminderSchedulerIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private Clock clock;

    @Test
    void schedulerAutomaticallyCreatesReminder() {


        AppUser owner = userRepository.save(
                new AppUser(
                        "scheduler_" + UUID.randomUUID().toString().substring(0, 8),
                        "unused-password-hash",
                        "USER"
                )
        );


        Task task = new Task(
                null,
                "Automatic reminder",
                "Scheduler integration test",
                TaskPriority.HIGH,
                TaskStatus.NEW,
                new HashSet<>()
        );

        task.setOwner(owner);

        task.setDueAt(
                clock.instant().minus(Duration.ofMinutes(1))
        );

        Task savedTask = taskRepository.save(task);


        await()
                .atMost(Duration.ofSeconds(5))
                .pollInterval(Duration.ofMillis(100))
                .untilAsserted(() -> {

                    Long count = jdbc.sql("""
                            SELECT COUNT(*)
                            FROM reminders
                            WHERE task_id = :taskId
                            """)
                            .param("taskId", savedTask.getId())
                            .query(Long.class)
                            .single();

                    assertEquals(1L, count);
                });
    }
}