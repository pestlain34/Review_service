package com.pestlain.review_service;

import com.jayway.jsonpath.JsonPath;
import com.pestlain.review_service.application.ApplicationRepository;
import com.pestlain.review_service.application.ApplicationStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

    private Client registerAndLogin() throws Exception {
        String credentials = """
                {"username":"client-%s","password":"IntegrationTest123!"}
                """.formatted(UUID.randomUUID());

        String registration = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials))
                .andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString();

        String login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        UUID userId = UUID.fromString(JsonPath.read(registration, "$.id"));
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

    private record Client(UUID id, String token) {
    }
}
