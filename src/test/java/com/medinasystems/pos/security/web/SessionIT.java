package com.medinasystems.pos.security.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.medinasystems.pos.TestcontainersConfiguration;
import com.medinasystems.pos.security.domain.AppUser;
import com.medinasystems.pos.security.infrastructure.AppUserRepository;

/**
 * Covers IT-02 (sessions) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": login, refresh and
 * logout against the real API and database, and the lock after five failed logins (423). Each test uses its own user,
 * so the tests do not depend on each other or on the initial administrator (IT-03 covers the first login).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("central")
class SessionIT {

    private static final String PASSWORD = "Session-Pass-123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    @DisplayName("Logs in with the right password and uses the access token on a protected endpoint")
    void loginGivesTokensThatOpenTheApi() throws Exception {
        String username = newUser();

        ResultActions login = login(username, PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.mustChangePassword").value(false));

        mockMvc.perform(get("/api/v1/me").header(AUTHORIZATION, bearer(read(login, "$.accessToken"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(username));
    }

    @Test
    @DisplayName("Rejects a wrong password, an unknown user and a missing or invalid token with 401")
    void rejectsBadCredentialsAndTokens() throws Exception {
        String username = newUser();

        login(username, "Wrong-Pass-999")
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        login("nobody-" + UUID.randomUUID(), PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        mockMvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(get("/api/v1/me").header(AUTHORIZATION, "Bearer not-a-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Rotates the refresh token: the new pair works and the old refresh token is refused")
    void refreshRotatesTheToken() throws Exception {
        ResultActions login = login(newUser(), PASSWORD).andExpect(status().isOk());
        String refresh = read(login, "$.refreshToken");

        ResultActions rotated = refresh(refresh).andExpect(status().isOk());
        String newRefresh = read(rotated, "$.refreshToken");

        assertThat(newRefresh).isNotEqualTo(refresh);
        mockMvc.perform(get("/api/v1/me").header(AUTHORIZATION, bearer(read(rotated, "$.accessToken"))))
                .andExpect(status().isOk());
        refresh(refresh)
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        refresh(newRefresh).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Logout revokes the refresh token, and an unknown token is ignored")
    void logoutRevokesTheRefreshToken() throws Exception {
        String refresh = read(login(newUser(), PASSWORD).andExpect(status().isOk()), "$.refreshToken");

        logout(refresh).andExpect(status().isNoContent());

        refresh(refresh).andExpect(status().isUnauthorized());
        logout("unknown-token").andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("Locks the account after five wrong passwords: even the right password then gets 423")
    void locksAfterFiveFailedLogins() throws Exception {
        String username = newUser();

        for (int attempt = 1; attempt <= 4; attempt++) {
            login(username, "Wrong-Pass-999").andExpect(status().isUnauthorized());
        }
        login(username, PASSWORD).andExpect(status().isOk());

        for (int attempt = 1; attempt <= 5; attempt++) {
            login(username, "Wrong-Pass-999").andExpect(status().isUnauthorized());
        }
        login(username, PASSWORD)
                .andExpect(status().is(423))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
        login(username, "Wrong-Pass-999").andExpect(status().is(423));
    }

    @Test
    @DisplayName("Answers bad credentials in English when the request asks for it")
    void answersInTheRequestedLanguage() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").header("Accept-Language", "en")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(newUser(), "Wrong-Pass-999")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Invalid credentials"));
    }

    /** A new active user who already changed the initial password, with a unique name. */
    private String newUser() {
        String username = "session-" + UUID.randomUUID().toString().substring(0, 8);
        String hash = passwordEncoder.encode(PASSWORD);
        AppUser user = new AppUser(username, hash, "Session User", null);
        user.changePassword(hash, Instant.now());
        users.save(user);
        return username;
    }

    private ResultActions login(String username, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(loginBody(username, password)));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content(tokenBody(refreshToken)));
    }

    private ResultActions logout(String refreshToken) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON)
                .content(tokenBody(refreshToken)));
    }

    private static String loginBody(String username, String password) {
        return "{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password);
    }

    private static String tokenBody(String refreshToken) {
        return "{\"refreshToken\":\"%s\"}".formatted(refreshToken);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
    }
}
