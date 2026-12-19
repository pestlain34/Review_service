package com.pestlain.review_service;

import com.jayway.jsonpath.JsonPath;
import com.pestlain.review_service.application.ApplicationRepository;
import com.pestlain.review_service.application.ApplicationStatus;
import com.pestlain.review_service.auth.user.UserRepository;
import com.pestlain.review_service.auth.user.UserStatus;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=test-only-jwt-secret-for-loan-application-integration-tests")
@AutoConfigureMockMvc
@Testcontainers
class ReviewServiceApplicationTests {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private UserRepository userRepository;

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
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(403, 404));
    }

    @Test
    void onlyOneConcurrentDecisionIsAccepted() throws Exception {
        var client = registerAndLogin();
        UUID applicationId = submitApplication(client);
        var firstEmployee = registerAndLogin(UserStatus.ADMIN);
        var secondEmployee = registerAndLogin(UserStatus.ADMIN);
        String rejectionReason = "Insufficient income";
        var transactions = new TransactionTemplate(transactionManager);

        var approval = new FutureTask<>(() -> makeDecision(firstEmployee, applicationId, """
                {"status":"APPROVED"}
                """));
        var rejection = new FutureTask<>(() -> makeDecision(secondEmployee, applicationId, """
                {"status":"REJECTED","rejectReason":"%s"}
                """.formatted(rejectionReason)));

        try (var executor = Executors.newFixedThreadPool(2)) {
            transactions.executeWithoutResult(transaction -> {
                jdbcTemplate.queryForObject("SELECT id FROM application WHERE id = ? FOR UPDATE",
                        UUID.class, applicationId);

                executor.execute(approval);
                executor.execute(rejection);

                Awaitility.await().atMost(Duration.ofSeconds(15)).until(() ->
                        jdbcTemplate.queryForObject("""
                                SELECT count(*) FROM pg_stat_activity
                                WHERE datname = current_database()
                                AND wait_event_type = 'Lock'
                                """, Long.class) >= 2);
            });

            int approvalStatus = approval.get(15, TimeUnit.SECONDS).getResponse().getStatus();
            int rejectionStatus = rejection.get(15, TimeUnit.SECONDS).getResponse().getStatus();
            assertThat(new int[]{approvalStatus, rejectionStatus}).containsExactlyInAnyOrder(200, 409);

            boolean approved = approvalStatus == 200;
            transactions.executeWithoutResult(transaction -> {
                var saved = applicationRepository.findByIdAndUserId(applicationId, client.id()).orElseThrow();
                assertThat(saved.getStatus()).isEqualTo(approved ? ApplicationStatus.APPROVED : ApplicationStatus.REJECTED);
                assertThat(saved.getDecidedBy().getId()).isEqualTo(approved ? firstEmployee.id() : secondEmployee.id());
                assertThat(saved.getRejectReason()).isEqualTo(approved ? null : rejectionReason);
            });
        }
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

        String login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        return new Client(userId, JsonPath.read(login, "$.accessToken"));
    }

    private UUID submitApplication(Client client) throws Exception {
        String response = mockMvc.perform(post("/api/applications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":100000,"month":12,"text":"Loan application"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.userId").value(client.id().toString()))
                .andReturn().getResponse().getContentAsString();

        return UUID.fromString(JsonPath.read(response, "$.id"));
    }

    private MvcResult makeDecision(Client employee, UUID applicationId, String request) throws Exception {
        return mockMvc.perform(patch("/api/applications/{id}/decision", applicationId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + employee.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andReturn();
    }

    private record Client(UUID id, String token) {
    }
}
