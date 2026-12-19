package com.pestlain.review_service;

import com.jayway.jsonpath.JsonPath;
import com.pestlain.review_service.application.ApplicationRepository;
import com.pestlain.review_service.application.ApplicationStatus;
import com.pestlain.review_service.auth.RefreshToken;
import com.pestlain.review_service.auth.RefreshTokenRepository;
import com.pestlain.review_service.auth.user.UserRepository;
import com.pestlain.review_service.auth.user.UserStatus;
import com.pestlain.review_service.idempotency.IdempotencyKeyRepository;
import com.pestlain.review_service.idempotency.IdempotencyService;
import com.pestlain.review_service.utils.HashUtils;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=test-only-jwt-secret-for-loan-application-integration-tests")
@AutoConfigureMockMvc
@Testcontainers
class ReviewServiceApplicationTests {
    private static final String APPLICATION_REQUEST = """
            {"amount":100000,"month":12,"text":"Loan application"}
            """;

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private HashUtils hashUtils;

    @Autowired
    private IdempotencyKeyRepository idempotencyKeyRepository;

    @Autowired
    private IdempotencyService idempotencyService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Test
    void clientCanSubmitAndReadTheirApplication() throws Exception {
        var client = registerAndLogin();
        UUID applicationId = submitApplication(client);

        var saved = applicationRepository.findByIdAndUserId(applicationId, client.id()).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(ApplicationStatus.SUBMITTED);
        assertThat(saved.getAmount()).isEqualByComparingTo("100000.00");
        assertThat(saved.getMonth()).isEqualTo(12);
        assertThat(saved.getText()).isEqualTo("Loan application");

        mockMvc.perform(get("/api/applications/{id}", applicationId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(applicationId.toString()))
                .andExpect(jsonPath("$.status").value("SUBMITTED"));
    }

    @Test
    void anotherClientCannotReadTheApplication() throws Exception {
        var owner = registerAndLogin();
        UUID applicationId = submitApplication(owner);
        var anotherClient = registerAndLogin();

        mockMvc.perform(get("/api/applications/{id}", applicationId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + anotherClient.token()))
                .andExpect(status().isNotFound());

        UUID ownId = submitApplication(anotherClient);
        mockMvc.perform(get("/api/applications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + anotherClient.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(ownId.toString()));
    }

    @Test
    void onlyEmployeesCanReviewApplications() throws Exception {
        var client = registerAndLogin();
        var employee = registerAndLogin(UserStatus.ADMIN);
        UUID id = submitApplication(client);

        mockMvc.perform(get("/api/applications")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/applications/pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.token()))
                .andExpect(status().isForbidden());
        assertThat(makeDecision(client, id, """
                {"status":"APPROVED"}
                """).getResponse().getStatus()).isEqualTo(403);

        mockMvc.perform(get("/api/applications/pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + employee.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(id.toString())));
        mockMvc.perform(get("/api/applications/{id}", id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + employee.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));

        assertThat(makeDecision(employee, id, """
                {"status":"APPROVED"}
                """).getResponse().getStatus()).isEqualTo(200);
        mockMvc.perform(get("/api/applications/pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + employee.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", not(hasItem(id.toString()))));
    }

    @Test
    void rejectionRequiresReasonAndDecisionCannotBeChanged() throws Exception {
        var client = registerAndLogin();
        var employee = registerAndLogin(UserStatus.ADMIN);
        UUID id = submitApplication(client);

        for (String request : List.of("""
                {"status":"SUBMITTED"}
                """, """
                {"status":"REJECTED"}
                """, """
                {"status":"REJECTED","rejectReason":" "}
                """)) {
            assertThat(makeDecision(employee, id, request).getResponse().getStatus()).isEqualTo(400);
        }
        assertThat(applicationRepository.findById(id).orElseThrow().getStatus()).isEqualTo(ApplicationStatus.SUBMITTED);

        assertThat(makeDecision(employee, id, """
                {"status":"REJECTED","rejectReason":"Insufficient income"}
                """).getResponse().getStatus()).isEqualTo(200);
        assertThat(makeDecision(employee, id, """
                {"status":"APPROVED"}
                """).getResponse().getStatus()).isEqualTo(409);
        mockMvc.perform(get("/api/applications/{id}", id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectReason").value("Insufficient income"));
    }

    @Test
    void invalidApplicationDataIsRejected() throws Exception {
        var client = registerAndLogin();
        for (String request : List.of(
                APPLICATION_REQUEST.replace("100000", "0"),
                APPLICATION_REQUEST.replace("100000", "10.001"),
                APPLICATION_REQUEST.replace("12", "0"),
                APPLICATION_REQUEST.replace("Loan application", " "))) {
            submitApplication(client, null, request).andExpect(status().isBadRequest());
        }
        assertThat(applicationRepository.findAllByUserId(client.id())).isEmpty();
    }

    @Test
    void onlyOneConcurrentDecisionIsAccepted() throws Exception {
        var client = registerAndLogin();
        UUID applicationId = submitApplication(client);
        var firstEmployee = registerAndLogin(UserStatus.ADMIN);
        var secondEmployee = registerAndLogin(UserStatus.ADMIN);
        String rejectionReason = "Insufficient income";
        var transactions = new TransactionTemplate(transactionManager);

        var results = concurrentlyWhileLocked(
                "SELECT id FROM application WHERE id = ? FOR UPDATE", applicationId,
                () -> makeDecision(firstEmployee, applicationId, """
                        {"status":"APPROVED"}
                        """),
                () -> makeDecision(secondEmployee, applicationId, """
                        {"status":"REJECTED","rejectReason":"%s"}
                        """.formatted(rejectionReason)));

        int approvalStatus = results.get(0).getResponse().getStatus();
        int rejectionStatus = results.get(1).getResponse().getStatus();
        assertThat(new int[]{approvalStatus, rejectionStatus}).containsExactlyInAnyOrder(200, 409);

        boolean approved = approvalStatus == 200;
        transactions.executeWithoutResult(transaction -> {
            var saved = applicationRepository.findByIdAndUserId(applicationId, client.id()).orElseThrow();
            assertThat(saved.getStatus()).isEqualTo(approved ? ApplicationStatus.APPROVED : ApplicationStatus.REJECTED);
            assertThat(saved.getDecidedBy().getId()).isEqualTo(approved ? firstEmployee.id() : secondEmployee.id());
            assertThat(saved.getRejectReason()).isEqualTo(approved ? null : rejectionReason);
        });
    }

    @Test
    void refreshRotatesTokenAndRevokesAllSessionsOnReuse() throws Exception {
        var client = registerAndLogin();
        var oldToken = findRefreshToken(client.refreshToken());
        assertThat(oldToken.getUserId()).isEqualTo(client.id());
        assertThat(oldToken.getTokenHash()).hasSize(64).isNotEqualTo(client.refreshToken());
        assertThat(oldToken.getRevokedAt()).isNull();

        var anotherSession = login(client.id(), client.credentials());
        var anotherClient = registerAndLogin();
        var response = refresh(client.refreshToken()).andExpect(status().isOk()).andReturn();
        String body = response.getResponse().getContentAsString();
        String newRefreshToken = JsonPath.read(body, "$.refreshToken");
        String newAccessToken = JsonPath.read(body, "$.accessToken");

        assertThat(newRefreshToken).isNotEqualTo(client.refreshToken());
        assertThat(findRefreshToken(client.refreshToken()).getRevokedAt()).isNotNull();
        assertThat(findRefreshToken(newRefreshToken).getRevokedAt()).isNull();

        mockMvc.perform(get("/api/applications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + newAccessToken))
                .andExpect(status().isOk());

        refresh(client.refreshToken()).andExpect(status().isUnauthorized());
        assertThat(refreshTokenRepository.findAllByUserIdAndRevokedAtIsNull(client.id())).isEmpty();
        assertThat(findRefreshToken(anotherSession.refreshToken()).getRevokedAt()).isNotNull();
        assertThat(findRefreshToken(anotherClient.refreshToken()).getRevokedAt()).isNull();
        refresh(newRefreshToken).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevokesRefreshToken() throws Exception {
        var client = registerAndLogin();

        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshRequest(client.refreshToken())))
                .andExpect(status().isOk());

        assertThat(findRefreshToken(client.refreshToken()).getRevokedAt()).isNotNull();
        refresh(client.refreshToken()).andExpect(status().isUnauthorized());
    }

    @Test
    void expiredRefreshTokenIsRejected() throws Exception {
        var client = registerAndLogin();
        var token = findRefreshToken(client.refreshToken());
        token.setExpiresAt(Instant.now().minusSeconds(60));
        refreshTokenRepository.saveAndFlush(token);

        refresh(client.refreshToken()).andExpect(status().isUnauthorized());
        assertThat(refreshTokenRepository.findAllByUserIdAndRevokedAtIsNull(client.id()))
                .extracting(RefreshToken::getId).containsExactly(token.getId());
    }

    @Test
    void concurrentRefreshSucceedsOnceAndRevokesAllTokens() throws Exception {
        var client = registerAndLogin();
        var results = concurrentlyWhileLocked("SELECT id FROM users WHERE id = ? FOR UPDATE", client.id(),
                () -> refresh(client.refreshToken()).andReturn(),
                () -> refresh(client.refreshToken()).andReturn());

        assertThat(results).extracting(result -> result.getResponse().getStatus()).containsExactlyInAnyOrder(200, 401);
        assertThat(refreshTokenRepository.findAllByUserIdAndRevokedAtIsNull(client.id())).isEmpty();
        assertThat(findRefreshToken(client.refreshToken()).getRevokedAt()).isNotNull();
    }

    @Test
    void sameIdempotencyKeyReplaysOriginalApplication() throws Exception {
        var client = registerAndLogin();
        String key = UUID.randomUUID().toString();
        var first = submitApplication(client, key, APPLICATION_REQUEST).andExpect(status().isCreated()).andReturn();
        UUID applicationId = applicationId(first);

        var employee = registerAndLogin(UserStatus.ADMIN);
        var decision = makeDecision(employee, applicationId, """
                {"status":"APPROVED"}
                """);
        assertThat(decision.getResponse().getStatus()).isEqualTo(200);

        var repeated = submitApplication(client, key, APPLICATION_REQUEST.replace("100000", "100000.00"))
                .andExpect(status().isCreated()).andReturn();

        assertSameApplication(first, repeated);
        assertThat(applicationRepository.findAllByUserId(client.id())).hasSize(1);
        assertThat(applicationRepository.findById(applicationId).orElseThrow().getStatus()).isEqualTo(ApplicationStatus.APPROVED);
    }

    @Test
    void sameIdempotencyKeyRejectsChangedRequest() throws Exception {
        var client = registerAndLogin();
        String key = UUID.randomUUID().toString();
        submitApplication(client, key, APPLICATION_REQUEST).andExpect(status().isCreated());

        for (String request : List.of(APPLICATION_REQUEST.replace("100000", "200000"),
                APPLICATION_REQUEST.replace("12", "24"), APPLICATION_REQUEST.replace("Loan application", "Other application"))) {
            submitApplication(client, key, request).andExpect(status().is(422));
        }

        assertThat(applicationRepository.findAllByUserId(client.id())).hasSize(1);
    }

    @Test
    void idempotencyKeysAreScopedToTheClient() throws Exception {
        var firstClient = registerAndLogin();
        var secondClient = registerAndLogin();
        String key = UUID.randomUUID().toString();

        UUID firstId = applicationId(submitApplication(firstClient, key, APPLICATION_REQUEST)
                .andExpect(status().isCreated()).andReturn());
        UUID secondId = applicationId(submitApplication(secondClient, key, APPLICATION_REQUEST)
                .andExpect(status().isCreated()).andReturn());

        assertThat(firstId).isNotEqualTo(secondId);
        assertThat(applicationRepository.findByIdAndUserId(firstId, firstClient.id())).isPresent();
        assertThat(applicationRepository.findByIdAndUserId(secondId, secondClient.id())).isPresent();
    }

    @Test
    void invalidIdempotencyKeysAndAmountsAreRejected() throws Exception {
        var client = registerAndLogin();
        for (String key : List.of("", " ", "x".repeat(256))) {
            submitApplication(client, key, APPLICATION_REQUEST).andExpect(status().isBadRequest());
        }

        String key = UUID.randomUUID().toString();
        submitApplication(client, key, APPLICATION_REQUEST.replace("100000", "10000000000000"))
                .andExpect(status().isBadRequest());

        assertThat(idempotencyKeyRepository.findByUserIdAndKeyValue(client.id(), key)).isEmpty();
        assertThat(applicationRepository.findAllByUserId(client.id())).isEmpty();
    }

    @Test
    void concurrentIdempotentRequestsCreateOneApplication() throws Exception {
        var client = registerAndLogin();
        String key = UUID.randomUUID().toString();
        var results = concurrentlyWhileLocked("SELECT id FROM users WHERE id = ? FOR UPDATE", client.id(),
                () -> submitApplication(client, key, APPLICATION_REQUEST).andReturn(),
                () -> submitApplication(client, key, APPLICATION_REQUEST).andReturn());

        assertThat(results).extracting(result -> result.getResponse().getStatus()).containsExactly(201, 201);
        assertSameApplication(results.get(0), results.get(1));
        assertThat(applicationRepository.findAllByUserId(client.id())).hasSize(1);
    }

    @Test
    void concurrentRequestsWithSameKeyAndDifferentDataConflict() throws Exception {
        var client = registerAndLogin();
        String key = UUID.randomUUID().toString();
        var results = concurrentlyWhileLocked("SELECT id FROM users WHERE id = ? FOR UPDATE", client.id(),
                () -> submitApplication(client, key, APPLICATION_REQUEST).andReturn(),
                () -> submitApplication(client, key, APPLICATION_REQUEST.replace("100000", "200000")).andReturn());

        assertThat(results).extracting(result -> result.getResponse().getStatus()).containsExactlyInAnyOrder(201, 422);
        assertThat(applicationRepository.findAllByUserId(client.id())).hasSize(1);
    }

    @Test
    void cleanupRemovesExpiredKeysAndPreservesApplications() throws Exception {
        var client = registerAndLogin();
        String expiredKey = UUID.randomUUID().toString();
        String freshKey = UUID.randomUUID().toString();

        submitApplication(client, expiredKey, APPLICATION_REQUEST).andExpect(status().isCreated());
        submitApplication(client, freshKey, APPLICATION_REQUEST).andExpect(status().isCreated());
        jdbcTemplate.update("UPDATE idempotency_key SET created_at = ? WHERE user_id = ? AND key_value = ?",
                Timestamp.from(Instant.now().minus(Duration.ofDays(8))), client.id(), expiredKey);

        idempotencyService.deleteExpiredKey();

        assertThat(idempotencyKeyRepository.findByUserIdAndKeyValue(client.id(), expiredKey)).isEmpty();
        assertThat(idempotencyKeyRepository.findByUserIdAndKeyValue(client.id(), freshKey)).isPresent();
        assertThat(applicationRepository.findAllByUserId(client.id())).hasSize(2);
    }

    private Client registerAndLogin() throws Exception {
        return registerAndLogin(UserStatus.USER);
    }

    private Client registerAndLogin(UserStatus role) throws Exception {
        String credentials = """
                {"username":"client-%s","password":"IntegrationTest123!"}
                """.formatted(UUID.randomUUID());

        String registration = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials))
                .andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString();

        UUID userId = UUID.fromString(JsonPath.read(registration, "$.id"));
        if (role == UserStatus.ADMIN) {
            var user = userRepository.findById(userId).orElseThrow();
            user.setRole(role);
            userRepository.saveAndFlush(user);
        }

        return login(userId, credentials);
    }

    private Client login(UUID userId, String credentials) throws Exception {
        String response = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        return new Client(userId, JsonPath.read(response, "$.accessToken"),
                JsonPath.read(response, "$.refreshToken"), credentials);
    }

    private UUID submitApplication(Client client) throws Exception {
        var response = submitApplication(client, null, APPLICATION_REQUEST)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.userId").value(client.id().toString()))
                .andReturn();

        return applicationId(response);
    }

    private ResultActions submitApplication(Client client, String key, String body) throws Exception {
        var request = post("/api/applications")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return mockMvc.perform(request);
    }

    private UUID applicationId(MvcResult response) throws Exception {
        return UUID.fromString(JsonPath.read(response.getResponse().getContentAsString(), "$.id"));
    }

    private void assertSameApplication(MvcResult original, MvcResult repeated) throws Exception {
        assertThat(repeated.getResponse().getHeader(HttpHeaders.LOCATION))
                .isEqualTo(original.getResponse().getHeader(HttpHeaders.LOCATION));
        assertThat(repeated.getResponse().getContentAsString()).isEqualTo(original.getResponse().getContentAsString());
    }

    private ResultActions refresh(String token) throws Exception {
        return mockMvc.perform(post("/api/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(refreshRequest(token)));
    }

    private String refreshRequest(String token) {
        return """
                {"refreshToken":"%s"}
                """.formatted(token);
    }

    private RefreshToken findRefreshToken(String token) {
        return refreshTokenRepository.findByTokenHash(hashUtils.sha256(token)).orElseThrow();
    }

    private <T> List<T> concurrentlyWhileLocked(String lockQuery, UUID rowId,
                                                Callable<T> first, Callable<T> second) throws Exception {
        var firstTask = new FutureTask<>(first);
        var secondTask = new FutureTask<>(second);
        var transactions = new TransactionTemplate(transactionManager);

        try (var executor = Executors.newFixedThreadPool(2)) {
            transactions.executeWithoutResult(transaction -> {
                jdbcTemplate.queryForObject(lockQuery, UUID.class, rowId);
                executor.execute(firstTask);
                executor.execute(secondTask);

                Awaitility.await().atMost(Duration.ofSeconds(15)).until(() ->
                        jdbcTemplate.queryForObject("""
                                SELECT count(*) FROM pg_stat_activity
                                WHERE datname = current_database()
                                AND wait_event_type = 'Lock'
                                """, Long.class) >= 2);
            });

            return List.of(firstTask.get(15, TimeUnit.SECONDS), secondTask.get(15, TimeUnit.SECONDS));
        }
    }

    private MvcResult makeDecision(Client employee, UUID applicationId, String request) throws Exception {
        return mockMvc.perform(patch("/api/applications/{id}/decision", applicationId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + employee.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andReturn();
    }

    private record Client(UUID id, String token, String refreshToken, String credentials) {
    }
}
