package org.kirakara.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.kirakara.server.auth.CreateUserRequest;
import org.kirakara.server.auth.BootstrapAdminService;
import org.kirakara.server.auth.LoginRequest;
import org.kirakara.server.auth.ResetPasswordRequest;
import org.kirakara.server.auth.Role;
import org.kirakara.server.auth.UpdateUserRequest;
import org.kirakara.server.auth.UserAdminService;
import org.kirakara.server.auth.UserStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "kirakara.catalog-import.enabled=false",
    "kirakara.security.bootstrap-admin.enabled=false",
    "kirakara.security.cookie-secure=false"
})
class AuthSecurityIT {

    private static final String PASSWORD = "phase2-test-password";

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> requiredProperty("test.database.url"));
        registry.add("spring.datasource.username", () -> requiredProperty("test.database.username"));
        registry.add("spring.datasource.password", () ->
                System.getProperty("test.database.password", ""));
    }

    @Autowired
    private WebApplicationContext applicationContext;

    @Autowired
    private UserAdminService userAdminService;

    @Autowired
    private BootstrapAdminService bootstrapAdminService;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private ObjectMapper objectMapper;

    private MockMvc mockMvc;

    @BeforeEach
    void prepareUsers() {
        mockMvc = MockMvcBuilders.webAppContextSetup(applicationContext)
                .apply(springSecurity())
                .build();
        jdbcClient.sql("TRUNCATE TABLE app_users RESTART IDENTITY CASCADE").update();
        userAdminService.createAccount("submitter", "投稿者", PASSWORD, Set.of(Role.SUBMITTER));
        userAdminService.createAccount("reviewer", "审核者", PASSWORD, Set.of(Role.REVIEWER));
        userAdminService.createAccount("admin", "管理员", PASSWORD, Set.of(Role.ADMIN));
    }

    @Test
    void requiresCsrfUsesHttpOnlyHashedSessionsAndRevokesOnLogout() throws Exception {
        mockMvc.perform(post("/api/manage/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("admin", PASSWORD))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("csrf_invalid"));

        LoginSession login = login("admin", PASSWORD);
        assertThat(login.sessionCookie().isHttpOnly()).isTrue();
        assertThat(login.sessionCookie().getSecure()).isFalse();
        assertThat(login.sessionCookie().getPath()).isEqualTo("/api/manage");

        String storedHash = jdbcClient.sql("SELECT token_hash FROM user_sessions")
                .query(String.class)
                .single();
        String passwordHash = jdbcClient.sql(
                        "SELECT password_hash FROM app_users WHERE username = 'admin'")
                .query(String.class)
                .single();
        assertThat(storedHash).hasSize(64).doesNotContain(login.sessionCookie().getValue());
        assertThat(passwordHash).startsWith("{bcrypt}").isNotEqualTo(PASSWORD);

        Cookie freshCsrf = csrf(login.sessionCookie());
        mockMvc.perform(post("/api/manage/auth/logout")
                        .cookie(login.sessionCookie(), freshCsrf)
                        .header("X-XSRF-TOKEN", freshCsrf.getValue()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/manage/auth/me").cookie(login.sessionCookie()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("authentication_required"));
        assertThat(jdbcClient.sql("SELECT count(*) FROM user_sessions")
                .query(Long.class)
                .single()).isZero();
    }

    @Test
    void enforcesSubmitterReviewerAndAdminPermissionsOnTheServer() throws Exception {
        mockMvc.perform(get("/api/manage/songs"))
                .andExpect(status().isUnauthorized());

        LoginSession submitter = login("submitter", PASSWORD);
        mockMvc.perform(get("/api/manage/songs").cookie(submitter.sessionCookie()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/manage/users").cookie(submitter.sessionCookie()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("access_denied"));

        LoginSession reviewer = login("reviewer", PASSWORD);
        mockMvc.perform(get("/api/manage/auth/me").cookie(reviewer.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("SUBMITTER"))
                .andExpect(jsonPath("$.roles[1]").value("REVIEWER"));
        mockMvc.perform(get("/api/manage/songs").cookie(reviewer.sessionCookie()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/manage/users").cookie(reviewer.sessionCookie()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/manage/publication/status")
                        .cookie(reviewer.sessionCookie()))
                .andExpect(status().isForbidden());

        LoginSession admin = login("admin", PASSWORD);
        mockMvc.perform(get("/api/manage/auth/me").cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("SUBMITTER"))
                .andExpect(jsonPath("$.roles[1]").value("REVIEWER"))
                .andExpect(jsonPath("$.roles[2]").value("ADMIN"));
        mockMvc.perform(get("/api/manage/users").cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3));
        mockMvc.perform(get("/api/manage/publication/status")
                        .cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rankingSource").value("FIXED_SONG_STATS"));
    }

    @Test
    void letsOnlyAnAdminAssignRolesAndProtectsTheLastAdministrator() throws Exception {
        LoginSession admin = login("admin", PASSWORD);
        Cookie csrf = csrf(admin.sessionCookie());
        CreateUserRequest create = new CreateUserRequest(
                "future-reviewer",
                "未来审核者",
                "another-test-password",
                Set.of(Role.SUBMITTER));

        String created = mockMvc.perform(post("/api/manage/users")
                        .cookie(admin.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(create)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("SUBMITTER"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String createdId = objectMapper.readTree(created).get("id").asString();

        UpdateUserRequest promote = new UpdateUserRequest(
                "未来审核者", UserStatus.ACTIVE, Set.of(Role.REVIEWER));
        mockMvc.perform(patch("/api/manage/users/{id}", createdId)
                        .cookie(admin.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(promote)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("REVIEWER"));

        LoginSession promotedUser = login("future-reviewer", "another-test-password");
        mockMvc.perform(post("/api/manage/users/{id}/reset-password", createdId)
                        .cookie(admin.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ResetPasswordRequest("reset-test-password"))))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/manage/auth/me").cookie(promotedUser.sessionCookie()))
                .andExpect(status().isUnauthorized());

        long adminId = jdbcClient.sql("SELECT id FROM app_users WHERE username = 'admin'")
                .query(Long.class)
                .single();
        UpdateUserRequest demoteLastAdmin = new UpdateUserRequest(
                "管理员", UserStatus.ACTIVE, Set.of(Role.SUBMITTER));
        mockMvc.perform(patch("/api/manage/users/{id}", Long.toString(adminId))
                        .cookie(admin.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(demoteLastAdmin)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("last_admin_required"));
    }

    @Test
    void bootstrapsExactlyOneHashedInitialAdministratorIntoAnEmptyDatabase() {
        jdbcClient.sql("TRUNCATE TABLE app_users RESTART IDENTITY CASCADE").update();

        assertThat(bootstrapAdminService.createIfDatabaseHasNoUsers(
                        "initial-admin", "初始管理员", "bootstrap-test-password"))
                .isTrue();
        assertThat(bootstrapAdminService.createIfDatabaseHasNoUsers(
                        "second-admin", "第二管理员", "another-bootstrap-password"))
                .isFalse();

        var account = jdbcClient.sql("""
                        SELECT u.username, u.password_hash,
                               array_agg(ur.role ORDER BY ur.role) AS roles
                        FROM app_users u
                        JOIN user_roles ur ON ur.user_id = u.id
                        GROUP BY u.id, u.username, u.password_hash
                        """)
                .query((resultSet, rowNumber) -> new Object[] {
                    resultSet.getString("username"),
                    resultSet.getString("password_hash"),
                    resultSet.getArray("roles").getArray()
                })
                .single();
        assertThat(account[0]).isEqualTo("initial-admin");
        assertThat((String) account[1])
                .startsWith("{bcrypt}")
                .doesNotContain("bootstrap-test-password");
        assertThat((String[]) account[2]).containsExactly("ADMIN");
    }

    @Test
    void committedOpenApiMatchesTheRunningManagementContract() throws Exception {
        String actual = mockMvc.perform(get("/api/manage/openapi"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String committed = Files.readString(
                Path.of("openapi", "kirakara-manage.openapi.json"));

        assertThat(objectMapper.readTree(actual))
                .isEqualTo(objectMapper.readTree(committed));
    }

    private LoginSession login(String username, String password) throws Exception {
        Cookie csrf = csrf(null);
        var response = mockMvc.perform(post("/api/manage/auth/login")
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(username, password))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();
        Cookie sessionCookie = response.getCookie("KIRAKARA_SESSION");
        assertThat(sessionCookie).isNotNull();
        return new LoginSession(sessionCookie);
    }

    private Cookie csrf(Cookie sessionCookie) throws Exception {
        var request = get("/api/manage/auth/csrf");
        if (sessionCookie != null) {
            request.cookie(sessionCookie);
        }
        var response = mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();
        Cookie csrf = response.getCookie("XSRF-TOKEN");
        assertThat(csrf).isNotNull();
        return csrf;
    }

    private record LoginSession(Cookie sessionCookie) {
    }

    private static String requiredProperty(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is required by the migration-test profile");
        }
        return value;
    }
}
