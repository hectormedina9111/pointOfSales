package com.medinasystems.pos.security.web;

import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.medinasystems.pos.TestcontainersConfiguration;
import com.medinasystems.pos.support.MockMvcSessions;
import com.medinasystems.pos.support.TestData;
import com.medinasystems.pos.support.TestUsers;

/**
 * Covers IT-03 (first login) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": until the user changes
 * the initial password every endpoint answers 403 PASSWORD_CHANGE_REQUIRED, except reading the own profile, changing the
 * password and logging out; changing it closes every other session of the user.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("central")
@TestPropertySource(properties = "pos.security.admin-initial-password=" + TestData.ADMIN_INITIAL_PASSWORD)
class FirstLoginIT {

    private static final String ADMIN_INITIAL_PASSWORD = TestData.ADMIN_INITIAL_PASSWORD;
    private static final String INITIAL_PASSWORD = TestData.INITIAL_PASSWORD;
    private static final String NEW_PASSWORD = TestData.NEW_PASSWORD;
    private static final String PASSWORD_CHANGE_REQUIRED = "PASSWORD_CHANGE_REQUIRED";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext context;

    @Test
    @DisplayName("Creates the initial administrator with the configured password and asks to change it")
    void initialAdministratorMustChangePassword() throws Exception {
        String access = read(login("admin", ADMIN_INITIAL_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true)), "$.accessToken");

        mockMvc.perform(get("/api/v1/me").header(AUTHORIZATION, bearer(access)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("admin"))
                .andExpect(jsonPath("$.mustChangePassword").value(true));
        mockMvc.perform(get("/api/v1/products").header(AUTHORIZATION, bearer(access)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(PASSWORD_CHANGE_REQUIRED));
    }

    @Test
    @DisplayName("While the change is pending, answers 403 to everything but the profile, the change and the logout")
    void pendingChangeBlocksEverythingElse() throws Exception {
        String username = newUserWithInitialPassword();
        ResultActions login = login(username, INITIAL_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true));
        String access = read(login, "$.accessToken");

        mockMvc.perform(get("/api/v1/me").header(AUTHORIZATION, bearer(access)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true));
        for (String path : new String[] {"/api/v1/me/menus", "/api/v1/me/privileges", "/api/v1/products",
                "/api/v1/users", "/api/v1/does-not-exist"}) {
            mockMvc.perform(get(path).header(AUTHORIZATION, bearer(access)))
                    .andExpect(status().isForbidden())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value(PASSWORD_CHANGE_REQUIRED));
        }
        mockMvc.perform(post("/api/v1/products").header(AUTHORIZATION, bearer(access))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(PASSWORD_CHANGE_REQUIRED));
        mockMvc.perform(post("/api/v1/auth/logout").header(AUTHORIZATION, bearer(access))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tokenBody(read(login, "$.refreshToken"))))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("Changing the password ends the pending state and closes every other session of the user")
    void changingThePasswordClosesOtherSessions() throws Exception {
        String username = newUserWithInitialPassword();
        ResultActions first = login(username, INITIAL_PASSWORD).andExpect(status().isOk());
        ResultActions second = login(username, INITIAL_PASSWORD).andExpect(status().isOk());

        changePassword(read(first, "$.accessToken"), INITIAL_PASSWORD, NEW_PASSWORD)
                .andExpect(status().isNoContent());

        refresh(read(first, "$.refreshToken")).andExpect(status().isUnauthorized());
        refresh(read(second, "$.refreshToken")).andExpect(status().isUnauthorized());
        login(username, INITIAL_PASSWORD).andExpect(status().isUnauthorized());
        String access = read(login(username, NEW_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(false)), "$.accessToken");
        mockMvc.perform(get("/api/v1/me/menus").header(AUTHORIZATION, bearer(access)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/me").header(AUTHORIZATION, bearer(access)))
                .andExpect(jsonPath("$.mustChangePassword").value(false));
    }

    @Test
    @DisplayName("Keeps the pending state when the change is refused: wrong current, too short or the same password")
    void refusedChangeKeepsThePendingState() throws Exception {
        String username = newUserWithInitialPassword();
        String access = read(login(username, INITIAL_PASSWORD), "$.accessToken");

        changePassword(access, TestData.WRONG_PASSWORD, NEW_PASSWORD)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("INVALID_CURRENT_PASSWORD"));
        changePassword(access, INITIAL_PASSWORD, "short")
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("password.too_short"));
        changePassword(access, INITIAL_PASSWORD, INITIAL_PASSWORD)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("password.same_as_current"));

        login(username, INITIAL_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true));
    }

    /** A new user created by an administrator through the user service, so the change is pending. */
    private String newUserWithInitialPassword() {
        return TestUsers.of(context).withPendingPassword();
    }

    private ResultActions login(String username, String password) throws Exception {
        return MockMvcSessions.login(mockMvc, username, password);
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return MockMvcSessions.refresh(mockMvc, refreshToken);
    }

    private ResultActions changePassword(String access, String current, String next) throws Exception {
        return mockMvc.perform(post("/api/v1/me/password").header(AUTHORIZATION, bearer(access))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(current, next)));
    }

    private static String tokenBody(String refreshToken) {
        return "{\"refreshToken\":\"%s\"}".formatted(refreshToken);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String read(ResultActions result, String path) throws Exception {
        return MockMvcSessions.read(result, path);
    }
}
