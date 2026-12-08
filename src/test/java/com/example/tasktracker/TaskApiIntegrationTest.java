package com.example.tasktracker;

import com.example.tasktracker.scheduler.DueReminderJob;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "security.jwt.secret=0123456789abcdef0123456789abcdef",
                "management.endpoints.web.exposure.include=health,info,metrics",
                "management.endpoint.health.probes.enabled=true",
                "management.endpoint.health.group.readiness.include=readinessState,db",
                "management.endpoint.health.show-details=when-authorized",
                "management.endpoint.health.roles=ADMIN",
                "app.scheduling.enabled=false"
        }
)
@Testcontainers
@AutoConfigureWebTestClient(timeout = "PT30S")
@Tag("integration")
class TaskApiIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    private static final String TEST_PASSWORD = "Password123!";

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private DueReminderJob dueReminderJob;
    @Autowired
    private Clock clock;


    private WebTestClient rest;

    private String username;

    @BeforeEach
    void configureAuthenticatedClient() {

        username = "integration_" +
                UUID.randomUUID().toString().substring(0, 8);

        registerUser(username, TEST_PASSWORD);

        String token = loginUser(username, TEST_PASSWORD);

        rest = authenticatedClient(token);
    }

    private Map<?, ?> registerUser(String username, String password) {

        Map<?, ?> response = webTestClient.post()
                .uri("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "username", username,
                        "password", password
                ))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(Map.class)
                .returnResult()
                .getResponseBody();

        Assertions.assertNotNull(response);
        Assertions.assertFalse(response.containsKey("password"));
        Assertions.assertFalse(response.containsKey("passwordHash"));
        Assertions.assertFalse(response.containsKey("password_hash"));

        return response;
    }

    private String loginUser(String username, String password) {

        Map<?, ?> response = webTestClient.post()
                .uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "username", username,
                        "password", password
                ))
                .exchange()
                .expectStatus().isOk()
                .expectBody(Map.class)
                .returnResult()
                .getResponseBody();

        Assertions.assertNotNull(response);
        Assertions.assertNotNull(response.get("token"));
        Assertions.assertNotNull(response.get("expiresIn"));

        Assertions.assertFalse(response.containsKey("password"));
        Assertions.assertFalse(response.containsKey("passwordHash"));
        Assertions.assertFalse(response.containsKey("password_hash"));

        return (String) response.get("token");
    }

    private WebTestClient authenticatedClient(String token) {

        return webTestClient.mutate()
                .defaultHeaders(headers ->
                        headers.setBearerAuth(token))
                .build();
    }

    private String registerAndLogin(String username) {

        registerUser(username, TEST_PASSWORD);

        return loginUser(username, TEST_PASSWORD);
    }

    private String createTask(WebTestClient client, String title) {

        Map<?, ?> response = client.post()
                .uri("/api/tasks")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "title", title,
                        "description", "Integration test description",
                        "priority", "HIGH"
                ))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(Map.class)
                .returnResult()
                .getResponseBody();

        Assertions.assertNotNull(response);
        Assertions.assertNotNull(response.get("id"));

        return String.valueOf(response.get("id"));
    }

    private long countTasksById(String taskId) {

        return jdbc.sql(
                        "SELECT count(*) FROM tasks WHERE id = :taskId"
                )
                .param("taskId", Long.parseLong(taskId))
                .query(Long.class)
                .single();
    }
    private long countRemindersByTaskId(String taskId) {

        return jdbc.sql(
                        "SELECT count(*) FROM reminders WHERE task_id = :taskId"
                )
                .param("taskId", Long.parseLong(taskId))
                .query(Long.class)
                .single();
    }

    @Test
    void fullTaskLifecycle_createReadUpdateList() {

        Map<?, ?> created = rest.post()
                .uri("/api/tasks")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "title", "Task from integration test",
                        "description", "Description",
                        "priority", "HIGH"
                ))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(Map.class)
                .returnResult()
                .getResponseBody();

        Assertions.assertNotNull(created);

        Object taskId = created.get("id");

        rest.get()
                .uri("/api/tasks/" + taskId)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.title")
                .isEqualTo("Task from integration test")
                .jsonPath("$.priority")
                .isEqualTo("HIGH")
                .jsonPath("$.status")
                .isEqualTo("NEW");

        rest.patch()
                .uri("/api/tasks/" + taskId + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("status", "IN_PROGRESS"))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .returnResult();

        rest.patch()
                .uri("/api/tasks/" + taskId + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("status", "DONE"))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .returnResult();

        rest.get()
                .uri("/api/tasks")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$[?(@.id ==" + taskId + ")].status")
                .isEqualTo("DONE");
    }

    @Test
    void forbiddenStatusTransitions_return400() {

        String taskId = createTask(rest, "Status rules");

        rest.patch()
                .uri("/api/tasks/" + taskId + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("status", "DONE"))
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("INVALID_STATUS_TRANSITION");

        rest.patch()
                .uri("/api/tasks/" + taskId + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("status", "CANCELLED"))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .returnResult();

        rest.patch()
                .uri("/api/tasks/" + taskId + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("status", "NEW"))
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .returnResult();
    }

    @Test
    void addDuplicateTag_returns409_andDatabaseKeepsSingleRow() {

        String taskId = createTask(rest, "Task for tags");

        rest.post()
                .uri("/api/tasks/" + taskId + "/tags")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("tag", "backend"))
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .returnResult();

        rest.post()
                .uri("/api/tasks/" + taskId + "/tags")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("tag", "backend"))
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody()
                .returnResult();

        Integer tagsCount = jdbc.sql(
                        "SELECT count(*) FROM task_tags WHERE task_id = :taskId"
                )
                .param("taskId", Long.parseLong(taskId))
                .query(Integer.class)
                .single();

        Assertions.assertEquals(1, tagsCount);
    }
    @RepeatedTest(20)
    void addSameTagInParallel_onlyOneRequestWins() throws Exception {

        int threadCount = 20;


        String taskId = createTask(
                rest,
                "Parallel tags " + UUID.randomUUID()
        );


        String tag = "backend";

        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);

        List<Future<Integer>> futures = new ArrayList<>();
        List<Integer> statuses = new ArrayList<>();

        try (ExecutorService pool =
                     Executors.newFixedThreadPool(threadCount)) {

            for (int i = 0; i < threadCount; i++) {

                futures.add(pool.submit(() -> {

                    ready.countDown();

                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException(
                                "Поток не дождался общего старта"
                        );
                    }

                    return rest.post()
                            .uri("/api/tasks/{id}/tags", taskId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .bodyValue(Map.of("tag", tag))
                            .exchange()
                            .expectBody()
                            .returnResult()
                            .getStatus()
                            .value();
                }));
            }

            boolean allReady = ready.await(10, TimeUnit.SECONDS);

            start.countDown();

            Assertions.assertTrue(
                    allReady,
                    "Не все потоки подготовились к старту"
            );

            for (Future<Integer> future : futures) {
                statuses.add(future.get(60, TimeUnit.SECONDS));
            }
        }

        System.out.println("Все статусы запросов: " + statuses);

        long created = statuses.stream()
                .filter(code -> code == 201)
                .count();

        long conflicts = statuses.stream()
                .filter(code -> code == 409)
                .count();

        long serverErrors = statuses.stream()
                .filter(code -> code == 500)
                .count();

        System.out.println("HTTP 201: " + created);
        System.out.println("HTTP 409: " + conflicts);
        System.out.println("HTTP 500: " + serverErrors);

        Assertions.assertEquals(threadCount, statuses.size());
        Assertions.assertEquals(1, created);
        Assertions.assertEquals(19, conflicts);
        Assertions.assertEquals(0, serverErrors);


        Integer tagsCount = jdbc.sql(
                        "SELECT count(*) FROM task_tags WHERE task_id = :taskId")
                .param("taskId", Long.parseLong(taskId))
                .query(Integer.class)
                .single();

        System.out.println("Количество тегов в БД: " + tagsCount);

        Assertions.assertEquals(1, tagsCount);
    }

    @Test
    void deleteTask_removeAssociatedTags() {

        String taskId = createTask(rest, "Task for deletion");

        rest.post()
                .uri("/api/tasks/" + taskId + "/tags")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("tag", "newtag"))
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .returnResult();

        rest.delete()
                .uri("/api/tasks/" + taskId)
                .exchange()
                .expectStatus().isNoContent()
                .expectBody()
                .returnResult();

        Integer tagsCount = jdbc.sql(
                        "SELECT count(*) FROM task_tags WHERE task_id = :taskId"
                )
                .param("taskId", Long.parseLong(taskId))
                .query(Integer.class)
                .single();

        Assertions.assertEquals(0, tagsCount);
    }

    @Test
    void statistics_returnsOnlyCurrentUsersNumbers() {

        rest.post()
                .uri("/api/tasks")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "title", "Statistics task",
                        "description", "Check statistics",
                        "priority", "MEDIUM"
                ))
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .returnResult();

        Map<?, ?> apiResponse = rest.get()
                .uri("/api/tasks/statistics")
                .exchange()
                .expectStatus().isOk()
                .expectBody(Map.class)
                .returnResult()
                .getResponseBody();

        List<Map<String, Object>> dbStats = jdbc.sql(
                        "SELECT status, count(*) AS cnt " +
                                "FROM tasks " +
                                "WHERE owner_id = " +
                                "(SELECT id FROM users WHERE username = :username) " +
                                "GROUP BY status"
                )
                .param("username", username)
                .query()
                .listOfRows();

        Assertions.assertNotNull(apiResponse);

        Map<String, Long> expectedStatusCounts = new HashMap<>();

        for (Map<String, Object> row : dbStats) {

            expectedStatusCounts.put(
                    (String) row.get("status"),
                    ((Number) row.get("cnt")).longValue()
            );
        }

        Map<String, Object> actualStatusCounts =
                (Map<String, Object>) apiResponse.get("mapStatus");

        Assertions.assertNotNull(actualStatusCounts);

        Assertions.assertEquals(
                expectedStatusCounts.size(),
                actualStatusCounts.size()
        );

        expectedStatusCounts.forEach((status, count) ->
                Assertions.assertEquals(
                        count.longValue(),
                        ((Number) actualStatusCounts.get(status)).longValue()
                )
        );
    }

    @Test
    void getTasks_withoutToken_returns401() {

        webTestClient.get()
                .uri("/api/tasks")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .returnResult();
    }

    @Test
    void getTasks_returnsOnlyOwnTasks() {

        createTask(rest, "Anna task");

        String bobToken = registerAndLogin(
                "bob_" + UUID.randomUUID().toString().substring(0, 8)
        );

        WebTestClient bobClient = authenticatedClient(bobToken);

        createTask(bobClient, "Bob task");

        List<Map> tasks = rest.get()
                .uri("/api/tasks")
                .exchange()
                .expectStatus().isOk()
                .expectBodyList(Map.class)
                .returnResult()
                .getResponseBody();

        Assertions.assertNotNull(tasks);

        List<String> titles = tasks.stream()
                .map(task -> (String) task.get("title"))
                .toList();

        Assertions.assertTrue(titles.contains("Anna task"));
        Assertions.assertFalse(titles.contains("Bob task"));
    }

    @Test
    void getForeignTask_returns404_andTaskStillExists() {

        String taskId = createTask(rest, "Anna private task");

        String bobToken = registerAndLogin(
                "bob_" + UUID.randomUUID().toString().substring(0, 8)
        );

        WebTestClient bobClient = authenticatedClient(bobToken);

        bobClient.get()
                .uri("/api/tasks/" + taskId)
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .returnResult();

        Assertions.assertEquals(1L, countTasksById(taskId));
    }

    @Test
    void updateForeignTask_returns404_andDataDoesNotChange() {

        String taskId = createTask(rest, "Original title");

        String bobToken = registerAndLogin(
                "bob_" + UUID.randomUUID().toString().substring(0, 8)
        );

        WebTestClient bobClient = authenticatedClient(bobToken);

        bobClient.put()
                .uri("/api/tasks/" + taskId + "/update")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "title", "Hacked title",
                        "description", "Hacked description"
                ))
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .returnResult();

        String actualTitle = jdbc.sql(
                        "SELECT title FROM tasks WHERE id = :taskId"
                )
                .param("taskId", Long.parseLong(taskId))
                .query(String.class)
                .single();

        Assertions.assertEquals("Original title", actualTitle);
    }

    @Test
    void deleteForeignTask_returns404_andTaskStillExists() {

        String taskId = createTask(rest, "Anna task");

        String bobToken = registerAndLogin(
                "bob_" + UUID.randomUUID().toString().substring(0, 8)
        );

        WebTestClient bobClient = authenticatedClient(bobToken);

        bobClient.delete()
                .uri("/api/tasks/" + taskId)
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .returnResult();

        Assertions.assertEquals(1L, countTasksById(taskId));
    }

    @Test
    void changeForeignTaskStatus_returns404_andStatusUnchanged() {

        String taskId = createTask(rest, "Anna status task");

        String bobToken = registerAndLogin(
                "bob_" + UUID.randomUUID().toString().substring(0, 8)
        );

        WebTestClient bobClient = authenticatedClient(bobToken);

        bobClient.patch()
                .uri("/api/tasks/" + taskId + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("status", "IN_PROGRESS"))
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .returnResult();

        String actualStatus = jdbc.sql(
                        "SELECT status FROM tasks WHERE id = :taskId"
                )
                .param("taskId", Long.parseLong(taskId))
                .query(String.class)
                .single();

        Assertions.assertEquals("NEW", actualStatus);
    }

    @Test
    void changeForeignTaskPriority_returns404_andPriorityUnchanged() {

        String taskId = createTask(rest, "Anna priority task");

        String bobToken = registerAndLogin(
                "bob_" + UUID.randomUUID().toString().substring(0, 8)
        );

        WebTestClient bobClient = authenticatedClient(bobToken);

        bobClient.patch()
                .uri("/api/tasks/" + taskId + "/priority")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("priority", "LOW"))
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .returnResult();

        String actualPriority = jdbc.sql(
                        "SELECT priority FROM tasks WHERE id = :taskId"
                )
                .param("taskId", Long.parseLong(taskId))
                .query(String.class)
                .single();

        Assertions.assertEquals("HIGH", actualPriority);
    }

    @Test
    void addTagToForeignTask_returns404_andTagNotCreated() {

        String taskId = createTask(rest, "Anna tag task");

        String bobToken = registerAndLogin(
                "bob_" + UUID.randomUUID().toString().substring(0, 8)
        );

        WebTestClient bobClient = authenticatedClient(bobToken);

        bobClient.post()
                .uri("/api/tasks/" + taskId + "/tags")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("tag", "hacked"))
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .returnResult();

        Integer tagCount = jdbc.sql(
                        "SELECT count(*) FROM task_tags WHERE task_id = :taskId"
                )
                .param("taskId", Long.parseLong(taskId))
                .query(Integer.class)
                .single();

        Assertions.assertEquals(0, tagCount);
    }

    @Test
    void adminTasks_userRole_returns403() {

        rest.get()
                .uri("/api/admin/tasks")
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .returnResult();
    }

    @Test
    void adminTasks_adminRole_returns200() {

        jdbc.sql(
                        "UPDATE users SET role = 'ADMIN' WHERE username = :username"
                )
                .param("username", username)
                .update();

        String adminToken = loginUser(username, TEST_PASSWORD);

        WebTestClient adminClient = authenticatedClient(adminToken);

        adminClient.get()
                .uri("/api/admin/tasks")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .returnResult();
    }

    @Test
    void registration_passwordIsHashedAndNotReturned() {

        String newUsername = "secure_" +
                UUID.randomUUID().toString().substring(0, 8);

        Map<?, ?> response = registerUser(
                newUsername,
                TEST_PASSWORD
        );

        Assertions.assertNotNull(response.get("id"));
        Assertions.assertEquals(newUsername, response.get("username"));
        Assertions.assertEquals("USER", response.get("role"));

        String passwordHash = jdbc.sql(
                        "SELECT password_hash FROM users WHERE username = :username"
                )
                .param("username", newUsername)
                .query(String.class)
                .single();

        Assertions.assertNotEquals(TEST_PASSWORD, passwordHash);

        Assertions.assertTrue(
                passwordHash.startsWith("$2a$") ||
                        passwordHash.startsWith("$2b$") ||
                        passwordHash.startsWith("$2y$")
        );

        Assertions.assertTrue(
                passwordEncoder.matches(TEST_PASSWORD, passwordHash)
        );
    }

    @Test
    void registerDuplicateUsername_returns409_andDatabaseKeepsOneUser() {

        webTestClient.post()
                .uri("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "username", username,
                        "password", TEST_PASSWORD
                ))
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody()
                .returnResult();

        Integer userCount = jdbc.sql(
                        "SELECT count(*) FROM users WHERE username = :username"
                )
                .param("username", username)
                .query(Integer.class)
                .single();

        Assertions.assertEquals(1, userCount);
    }

    @Test
    void login_wrongUsernameAndWrongPassword_returnsSame401Error() {

        Map<?, ?> wrongUsername = webTestClient.post()
                .uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "username", "missing_" +
                                UUID.randomUUID().toString().substring(0, 8),
                        "password", TEST_PASSWORD
                ))
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody(Map.class)
                .returnResult()
                .getResponseBody();

        Map<?, ?> wrongPassword = webTestClient.post()
                .uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "username", username,
                        "password", "WrongPassword123!"
                ))
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody(Map.class)
                .returnResult()
                .getResponseBody();

        Assertions.assertNotNull(wrongUsername);
        Assertions.assertNotNull(wrongPassword);

        Assertions.assertEquals(
                wrongUsername.get("code"),
                wrongPassword.get("code")
        );

        Assertions.assertEquals(
                wrongUsername.get("message"),
                wrongPassword.get("message")
        );

        Assertions.assertEquals(
                wrongUsername.get("path"),
                wrongPassword.get("path")
        );
    }

    @Test
    void login_responseDoesNotContainPasswordOrPasswordHash() {

        Map<?, ?> response = webTestClient.post()
                .uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "username", username,
                        "password", TEST_PASSWORD
                ))
                .exchange()
                .expectStatus().isOk()
                .expectBody(Map.class)
                .returnResult()
                .getResponseBody();

        Assertions.assertNotNull(response);
        Assertions.assertNotNull(response.get("token"));

        Assertions.assertFalse(response.containsKey("password"));
        Assertions.assertFalse(response.containsKey("passwordHash"));
        Assertions.assertFalse(response.containsKey("password_hash"));
    }

    @Test
    void actuatorHealth_anonymous_returns200WithoutComponents() {

        Map<?, ?> response = webTestClient.get()
                .uri("/actuator/health")
                .exchange()
                .expectStatus().isOk()
                .expectBody(Map.class)
                .returnResult()
                .getResponseBody();

        Assertions.assertNotNull(response);
        Assertions.assertEquals("UP", response.get("status"));
        Assertions.assertFalse(response.containsKey("components"));
    }

    @Test
    void actuatorInfo_anonymous_returns401() {

        webTestClient.get()
                .uri("/actuator/info")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .returnResult();
    }

    @Test
    void actuatorInfo_userRole_returns403() {

        rest.get()
                .uri("/actuator/info")
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .returnResult();
    }

    @Test
    void actuatorInfo_adminRole_returns200() {

        jdbc.sql(
                        "UPDATE users SET role = 'ADMIN' WHERE username = :username"
                )
                .param("username", username)
                .update();

        String adminToken = loginUser(username, TEST_PASSWORD);

        WebTestClient adminClient = authenticatedClient(adminToken);

        adminClient.get()
                .uri("/actuator/info")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .returnResult();
    }
    @ExtendWith(OutputCaptureExtension.class)
    @Test
    void logs_doNotContainPasswordOrToken(CapturedOutput output) {

        String testUsername = "logging_" +
                UUID.randomUUID().toString().substring(0, 8);


        registerUser(testUsername, TEST_PASSWORD);


        String token = loginUser(testUsername, TEST_PASSWORD);


        WebTestClient client = authenticatedClient(token);


        client.get()
                .uri("/api/tasks")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .returnResult();


        String logs = output.getAll();


        Assertions.assertFalse(
                logs.contains(TEST_PASSWORD),
                "Пароль попал в логи!"
        );

        Assertions.assertFalse(
                logs.contains(token),
                "JWT-токен попал в логи!"
        );
    }
    @Test
    void createTask_unsupportedMethod_returns405() {

        rest.put()
                .uri("/api/tasks")
                .exchange()
                .expectStatus()
                .isEqualTo(405)
                .expectBody()
                .returnResult();
    }

    @Test
    void shouldRegisterOnlyOneUserWithSameUsername() throws Exception {

        int threadCount = 50;

        String duplicateUsername = "parallel_" +
                UUID.randomUUID().toString().replace("-", "");

        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);

        List<Future<Integer>> futures = new ArrayList<>();

        List<Integer> statuses = new ArrayList<>();

        try (ExecutorService pool = Executors.newFixedThreadPool(threadCount)) {

            for (int i = 0; i < threadCount; i++) {

                futures.add(pool.submit(() -> {

                    ready.countDown();

                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Не дождались старта");
                    }

                    return webTestClient.post()
                            .uri("/api/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .bodyValue(Map.of(
                                    "username", duplicateUsername,
                                    "password", TEST_PASSWORD
                            ))
                            .exchange()
                            .expectBody()
                            .returnResult()
                            .getStatus()
                            .value();
                }));
            }

            boolean allReady = ready.await(10, TimeUnit.SECONDS);

            start.countDown();

            Assertions.assertTrue(allReady,
                    "Не все потоки подготовились к старту");

            for (Future<Integer> future : futures) {
                statuses.add(future.get(60, TimeUnit.SECONDS));
            }
        }

        long created = statuses.stream()
                .filter(status -> status == 201)
                .count();

        long conflicts = statuses.stream()
                .filter(status -> status == 409)
                .count();

        long serverErrors = statuses.stream()
                .filter(status -> status == 500)
                .count();

        System.out.println("Всего ответов: " + statuses.size());
        System.out.println("HTTP 201: " + created);
        System.out.println("HTTP 409: " + conflicts);
        System.out.println("HTTP 500: " + serverErrors);
        System.out.println("Все статусы: " + statuses);

        Assertions.assertEquals(50, statuses.size());
        Assertions.assertEquals(1, created);
        Assertions.assertEquals(49, conflicts);
        Assertions.assertEquals(0, serverErrors);

        Long usersCount = jdbc.sql(
                        "SELECT COUNT(*) FROM users WHERE username = :username")
                .param("username", duplicateUsername)
                .query(Long.class)
                .single();

        System.out.println("Количество пользователей в БД: " + usersCount);

        Assertions.assertEquals(1L, usersCount);
    }
    @Test
    void staleIfMatchReturns412AndKeepsLatestValue() {

        // Создаём задачу
        String taskId = createTask(
                rest,
                "ETag test " + UUID.randomUUID()
        );


        var initialResponse = rest.get()
                .uri("/api/tasks/{id}", taskId)
                .exchange()
                .expectStatus().isOk()
                .expectBody(Map.class)
                .returnResult();

        String oldEtag = initialResponse
                .getResponseHeaders()
                .getFirst(HttpHeaders.ETAG);

        Assertions.assertNotNull(oldEtag);


        var updateResponse = rest.patch()
                .uri("/api/tasks/{id}/priority", taskId)
                .header(HttpHeaders.IF_MATCH, oldEtag)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("priority", "LOW"))
                .exchange()
                .expectStatus().isOk()
                .expectBody(Map.class)
                .returnResult();

        String newEtag = updateResponse
                .getResponseHeaders()
                .getFirst(HttpHeaders.ETAG);

        Assertions.assertNotNull(newEtag);
        Assertions.assertNotEquals(oldEtag, newEtag);


        Map<?, ?> updatedBody = updateResponse.getResponseBody();

        Assertions.assertNotNull(updatedBody);
        Assertions.assertEquals(
                newEtag.replace("\"", ""),
                String.valueOf(updatedBody.get("version"))
        );


        rest.patch()
                .uri("/api/tasks/{id}/priority", taskId)
                .header(HttpHeaders.IF_MATCH, oldEtag)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("priority", "MEDIUM"))
                .exchange()
                .expectStatus()
                .isEqualTo(HttpStatus.PRECONDITION_FAILED)
                .expectBody()
                .returnResult();


        String priorityInDatabase = jdbc.sql(
                        "SELECT priority FROM tasks WHERE id = :id")
                .param("id", Long.parseLong(taskId))
                .query(String.class)
                .single();

        Assertions.assertEquals("LOW", priorityInDatabase);
    }
    private int patchPriority(
            WebTestClient client,
            String taskId,
            String etag,
            String priority) {

        return client.patch()
                .uri("/api/tasks/{id}/priority", taskId)
                .header(HttpHeaders.IF_MATCH, etag)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("priority", priority))
                .exchange()
                .expectBody()
                .returnResult()
                .getStatus()
                .value();
    }
    @RepeatedTest(20)
    void changePriority_twoParallelSameVersion_exactlyOneWins()
            throws Exception {

        // Создаём задачу
        String taskId = createTask(
                rest,
                "Parallel priority " + UUID.randomUUID()
        );

        // Получаем исходный ETag
        String etag = rest.get()
                .uri("/api/tasks/{id}", taskId)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .returnResult()
                .getResponseHeaders()
                .getFirst(HttpHeaders.ETAG);

        Assertions.assertNotNull(etag);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        List<Future<Integer>> futures = new ArrayList<>();

        List<Integer> statuses = new ArrayList<>();

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {

            for (String priority : List.of("LOW", "MEDIUM")) {

                futures.add(pool.submit(() -> {

                    ready.countDown();

                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException(
                                "Поток не дождался общего старта"
                        );
                    }

                    return patchPriority(rest, taskId, etag, priority);
                }));
            }

            boolean allReady = ready.await(10, TimeUnit.SECONDS);

            Assertions.assertTrue(allReady);

            // Одновременно разрешаем обоим запросам продолжить работу
            start.countDown();

            for (Future<Integer> future : futures) {
                statuses.add(future.get(60, TimeUnit.SECONDS));
            }
        }

        System.out.println("Результаты запросов: " + statuses);

        long successful = statuses.stream()
                .filter(code -> code == 200)
                .count();

        long conflicts = statuses.stream()
                .filter(code -> code == 409 || code == 412)
                .count();

        Assertions.assertEquals(2, statuses.size());
        Assertions.assertEquals(1, successful);
        Assertions.assertEquals(1, conflicts);

        // Проверяем версию непосредственно в PostgreSQL
        Long version = jdbc.sql(
                        "SELECT version FROM tasks WHERE id = :id")
                .param("id", Long.parseLong(taskId))
                .query(Long.class)
                .single();

        System.out.println("Версия задачи в БД: " + version);

        Assertions.assertEquals(1L, version);
    }
    @RepeatedTest(20)
    void changeStatus_twoParallelSameVersion_exactlyOneWins()
            throws Exception {

        // Создаём задачу со статусом NEW
        String taskId = createTask(
                rest,
                "Parallel status " + UUID.randomUUID()
        );

        // Получаем исходный ETag
        String etag = rest.get()
                .uri("/api/tasks/{id}", taskId)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .returnResult()
                .getResponseHeaders()
                .getFirst(HttpHeaders.ETAG);

        Assertions.assertNotNull(etag);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        List<Future<Integer>> futures = new ArrayList<>();
        List<Integer> statuses = new ArrayList<>();

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {

            for (String status : List.of("IN_PROGRESS", "CANCELLED")) {

                futures.add(pool.submit(() -> {

                    ready.countDown();

                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException(
                                "Поток не дождался общего старта"
                        );
                    }

                    return rest.patch()
                            .uri("/api/tasks/{id}/status", taskId)
                            .header(HttpHeaders.IF_MATCH, etag)
                            .contentType(MediaType.APPLICATION_JSON)
                            .bodyValue(Map.of("status", status))
                            .exchange()
                            .expectBody()
                            .returnResult()
                            .getStatus()
                            .value();
                }));
            }

            boolean allReady = ready.await(10, TimeUnit.SECONDS);

            Assertions.assertTrue(
                    allReady,
                    "Не все потоки подготовились к старту"
            );

            start.countDown();

            for (Future<Integer> future : futures) {
                statuses.add(future.get(60, TimeUnit.SECONDS));
            }
        }

        System.out.println("Результаты запросов: " + statuses);

        long successful = statuses.stream()
                .filter(code -> code == 200)
                .count();

        long conflicts = statuses.stream()
                .filter(code -> code == 409 || code == 412)
                .count();

        Assertions.assertEquals(2, statuses.size());
        Assertions.assertEquals(1, successful);
        Assertions.assertEquals(1, conflicts);

        // Проверяем итоговый статус в PostgreSQL
        String finalStatus = jdbc.sql(
                        "SELECT status FROM tasks WHERE id = :id")
                .param("id", Long.parseLong(taskId))
                .query(String.class)
                .single();

        System.out.println("Итоговый статус задачи: " + finalStatus);

        Assertions.assertTrue(
                List.of("IN_PROGRESS", "CANCELLED").contains(finalStatus)
        );

        // Проверяем версию в PostgreSQL
        Long version = jdbc.sql(
                        "SELECT version FROM tasks WHERE id = :id")
                .param("id", Long.parseLong(taskId))
                .query(Long.class)
                .single();

        Assertions.assertEquals(1L, version);
    }
    @Test
    void createDueReminders_twice_onlyOneReminderForOverdueOpenTask() {

        // Создаём три задачи
        String overdueOpenId = createTask(rest, "Overdue open task");
        String overdueDoneId = createTask(rest, "Overdue done task");
        String futureTaskId = createTask(rest, "Future task");

        // Получаем время через Clock
        OffsetDateTime overdue = OffsetDateTime.ofInstant(
                clock.instant().minus(Duration.ofHours(1)),
                ZoneOffset.UTC
        );

        OffsetDateTime future = OffsetDateTime.ofInstant(
                clock.instant().plus(Duration.ofHours(1)),
                ZoneOffset.UTC
        );

        // Первая задача: просроченная и открытая
        jdbc.sql("""
            UPDATE tasks
            SET due_at = :dueAt
            WHERE id = :taskId
            """)
                .param("dueAt", overdue)
                .param("taskId", Long.parseLong(overdueOpenId))
                .update();

        // Вторая задача: просроченная, но завершённая
        jdbc.sql("""
            UPDATE tasks
            SET due_at = :dueAt,
                status = 'DONE'
            WHERE id = :taskId
            """)
                .param("dueAt", overdue)
                .param("taskId", Long.parseLong(overdueDoneId))
                .update();

        // Третья задача: срок в будущем
        jdbc.sql("""
            UPDATE tasks
            SET due_at = :dueAt
            WHERE id = :taskId
            """)
                .param("dueAt", future)
                .param("taskId", Long.parseLong(futureTaskId))
                .update();

        // Первый запуск планировщика
        dueReminderJob.createDueReminders();

        // Второй запуск планировщика
        dueReminderJob.createDueReminders();

        // Проверяем количество напоминаний
        Assertions.assertEquals(
                1L,
                countRemindersByTaskId(overdueOpenId),
                "Для просроченной открытой задачи должно быть одно напоминание"
        );

        Assertions.assertEquals(
                0L,
                countRemindersByTaskId(overdueDoneId),
                "Для завершённой задачи напоминание создаваться не должно"
        );

        Assertions.assertEquals(
                0L,
                countRemindersByTaskId(futureTaskId),
                "Для будущей задачи напоминание создаваться не должно"
        );
    }
    @RepeatedTest(20)
    void createDueReminders_fourThreads_onlyOneReminder() throws Exception {

        int threadCount = 4;


        String taskId = createTask(
                rest,
                "Parallel reminder " + UUID.randomUUID()
        );


        OffsetDateTime overdue = OffsetDateTime.ofInstant(
                clock.instant().minus(Duration.ofHours(1)),
                ZoneOffset.UTC
        );

        jdbc.sql("""
            UPDATE tasks
            SET due_at = :dueAt
            WHERE id = :taskId
            """)
                .param("dueAt", overdue)
                .param("taskId", Long.parseLong(taskId))
                .update();


        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);

        List<Future<?>> futures = new ArrayList<>();

        try (ExecutorService pool =
                     Executors.newFixedThreadPool(threadCount)) {

            for (int i = 0; i < threadCount; i++) {

                futures.add(pool.submit(() -> {

                    ready.countDown();

                    try {
                        if (!start.await(10, TimeUnit.SECONDS)) {
                            throw new IllegalStateException(
                                    "Поток не дождался общего старта"
                            );
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("Поток был прерван до запуска напоминания", e);
                    }

                    dueReminderJob.createDueReminders();
                }));
            }

            boolean allReady = ready.await(10, TimeUnit.SECONDS);


            start.countDown();

            Assertions.assertTrue(
                    allReady,
                    "Не все потоки подготовились к запуску"
            );


            for (Future<?> future : futures) {
                future.get(60, TimeUnit.SECONDS);
            }
        }


        Assertions.assertEquals(
                1L,
                countRemindersByTaskId(taskId),
                "Четыре параллельных запуска должны создать только одно напоминание"
        );
    }
}
