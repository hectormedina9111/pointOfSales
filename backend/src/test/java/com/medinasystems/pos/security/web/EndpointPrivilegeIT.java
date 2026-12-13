package com.medinasystems.pos.security.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.medinasystems.pos.TestcontainersConfiguration;
import com.medinasystems.pos.security.application.PrivilegeService;
import com.medinasystems.pos.security.application.RoleService;
import com.medinasystems.pos.security.application.RoleView;
import com.medinasystems.pos.security.domain.PrivilegeType;
import com.medinasystems.pos.support.MockMvcSessions;
import com.medinasystems.pos.support.TestData;
import com.medinasystems.pos.support.TestUsers;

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

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext context;

    @Autowired
    private RoleService roles;

    @Autowired
    private PrivilegeService privileges;

    @Test
    @DisplayName("Answers 403 MISSING_PRIVILEGE without the privilege and opens the endpoint as soon as the role gets it")
    void grantAppliesAtTheNextRequest() throws Exception {
        RoleView role = newRole();
        String clerk = accessToken(newUser(role.code()));
        String admin = accessToken(newUser(TestData.ADMIN_ROLE));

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
        RoleView role = newRole();
        String clerk = accessToken(newUser(role.code()));
        String admin = accessToken(newUser(TestData.ADMIN_ROLE));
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
        RoleView role = newRole();
        String clerk = accessToken(newUser(role.code()));
        String admin = accessToken(newUser(TestData.ADMIN_ROLE));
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
        String clerk = accessToken(newUser(newRole().code()));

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
        RoleView role = newRole();
        String clerk = accessToken(newUser(role.code()));
        String admin = accessToken(newUser(TestData.ADMIN_ROLE));
        String code = privilegeCode("GET", "/api/v1/users");
        replacePrivileges(admin, role, List.of(code)).andExpect(status().isOk());

        List<String> clerkCodes = JsonPath.read(body(clerk, "/api/v1/me/privileges"), "$.codes");
        List<String> adminCodes = JsonPath.read(body(admin, "/api/v1/me/privileges"), "$.codes");

        assertThat(clerkCodes).containsExactly(code);
        assertThat(adminCodes).contains(code, privilegeCode("POST", "/api/v1/users"),
                privilegeCode("PUT", "/api/v1/roles/{id}/privileges"));
    }

    /** A new role with no privileges, created through the role service. */
    private RoleView newRole() {
        return roles.create(TestData.uniqueCode("IT_"), "Test role", "IT-04 role");
    }

    /** A new user with the given role, created through the user service. */
    private String newUser(String roleCode) {
        return TestUsers.of(context).withRoles(List.of(roleCode), List.of());
    }

    /** The code of the ENDPOINT privilege registered at startup for a method and path. */
    private String privilegeCode(String method, String path) {
        return privileges.list(PrivilegeType.ENDPOINT).stream()
                .filter(privilege -> method.equals(privilege.httpMethod()) && path.equals(privilege.pathPattern()))
                .findFirst().orElseThrow().code();
    }

    private ResultActions replacePrivileges(String adminToken, RoleView role, List<String> codes) throws Exception {
        String list = String.join(",", codes.stream().map(code -> "\"" + code + "\"").toList());
        return mockMvc.perform(put("/api/v1/roles/{id}/privileges", role.id())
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
        return MockMvcSessions.accessToken(mockMvc, username);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
