package com.medinasystems.pos.security.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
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
import com.medinasystems.pos.security.domain.Role;
import com.medinasystems.pos.security.infrastructure.AppUserRepository;
import com.medinasystems.pos.security.infrastructure.PrivilegeRepository;
import com.medinasystems.pos.security.infrastructure.RoleRepository;

/**
 * Covers IT-04 (endpoint privileges) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": an endpoint
 * answers 403 MISSING_PRIVILEGE without its ENDPOINT privilege, and a grant or a revoke on the role applies at the next
 * request, with the same access token and no new login. Each test creates its own role and users.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("central")
class EndpointPrivilegeIT {

    private static final String PASSWORD = "Privilege-Pass-123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private RoleRepository roles;

    @Autowired
    private PrivilegeRepository privileges;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    @DisplayName("Answers 403 MISSING_PRIVILEGE without the privilege and opens the endpoint as soon as the role gets it")
    void grantAppliesAtTheNextRequest() throws Exception {
        Role role = newRole();
        String clerk = accessToken(newUser(role));
        String admin = accessToken(newUser(roles.findByCode("ADMIN").orElseThrow()));

        mockMvc.perform(get("/api/v1/users").header(AUTHORIZATION, bearer(clerk)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MISSING_PRIVILEGE"));

        replacePrivileges(admin, role, List.of(privilegeCode("GET", "/api/v1/users"))).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/users").header(AUTHORIZATION, bearer(clerk)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    @DisplayName("Closes the endpoint again at the next request when the privilege is taken from the role")
    void revokeAppliesAtTheNextRequest() throws Exception {
        Role role = newRole();
        String clerk = accessToken(newUser(role));
        String admin = accessToken(newUser(roles.findByCode("ADMIN").orElseThrow()));
        replacePrivileges(admin, role, List.of(privilegeCode("GET", "/api/v1/users"))).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users").header(AUTHORIZATION, bearer(clerk))).andExpect(status().isOk());

        replacePrivileges(admin, role, List.of()).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/users").header(AUTHORIZATION, bearer(clerk)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MISSING_PRIVILEGE"));
    }

    @Test
    @DisplayName("A privilege opens only its own method and path: reading users does not allow creating one")
    void privilegeCoversOnlyItsMethodAndPath() throws Exception {
        Role role = newRole();
        String clerk = accessToken(newUser(role));
        String admin = accessToken(newUser(roles.findByCode("ADMIN").orElseThrow()));
        replacePrivileges(admin, role, List.of(privilegeCode("GET", "/api/v1/users"))).andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/users").header(AUTHORIZATION, bearer(clerk))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MISSING_PRIVILEGE"));
        mockMvc.perform(get("/api/v1/roles").header(AUTHORIZATION, bearer(clerk)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MISSING_PRIVILEGE"));
    }

    @Test
    @DisplayName("A user without privileges still reaches the exempt endpoints: own profile, menus and privileges")
    void exemptEndpointsNeedNoPrivilege() throws Exception {
        String clerk = accessToken(newUser(newRole()));

        mockMvc.perform(get("/api/v1/me").header(AUTHORIZATION, bearer(clerk))).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/me/menus").header(AUTHORIZATION, bearer(clerk)))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
        mockMvc.perform(get("/api/v1/me/privileges").header(AUTHORIZATION, bearer(clerk)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.codes").isEmpty());
    }

    @Test
    @DisplayName("Lists the granted codes in /me/privileges, and the administrator holds every endpoint privilege")
    void grantedCodesAreListed() throws Exception {
        Role role = newRole();
        String clerk = accessToken(newUser(role));
        String admin = accessToken(newUser(roles.findByCode("ADMIN").orElseThrow()));
        String code = privilegeCode("GET", "/api/v1/users");
        replacePrivileges(admin, role, List.of(code)).andExpect(status().isOk());

        List<String> clerkCodes = JsonPath.read(body(clerk, "/api/v1/me/privileges"), "$.codes");
        List<String> adminCodes = JsonPath.read(body(admin, "/api/v1/me/privileges"), "$.codes");

        assertThat(clerkCodes).containsExactly(code);
        assertThat(adminCodes).contains(code, privilegeCode("POST", "/api/v1/users"),
                privilegeCode("PUT", "/api/v1/roles/{id}/privileges"));
    }

    private Role newRole() {
        String suffix = UUID.randomUUID().toString().replaceAll("[^a-z]", "").toUpperCase();
        return roles.save(new Role("IT_" + suffix.substring(0, Math.min(8, suffix.length())) + "_"
                + System.nanoTime() % 100000, "Test role", "IT-04 role"));
    }

    /** A new active user with the given role, who already changed the initial password. */
    private String newUser(Role role) {
        String username = "priv-" + UUID.randomUUID().toString().substring(0, 8);
        String hash = passwordEncoder.encode(PASSWORD);
        AppUser user = new AppUser(username, hash, "Privilege User", null);
        user.changePassword(hash, Instant.now());
        user.addRole(role);
        users.save(user);
        return username;
    }

    private String privilegeCode(String method, String path) {
        return privileges.findByHttpMethodAndPathPattern(method, path).orElseThrow().getCode();
    }

    private ResultActions replacePrivileges(String adminToken, Role role, List<String> codes) throws Exception {
        String list = String.join(",", codes.stream().map(code -> "\"" + code + "\"").toList());
        return mockMvc.perform(put("/api/v1/roles/{id}/privileges", role.getId())
                .header(AUTHORIZATION, bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"privilegeCodes\":[" + list + "]}"));
    }

    private String body(String token, String path) throws Exception {
        return mockMvc.perform(get(path).header(AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private String accessToken(String username) throws Exception {
        ResultActions login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, PASSWORD)));
        return JsonPath.read(login.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.accessToken");
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
