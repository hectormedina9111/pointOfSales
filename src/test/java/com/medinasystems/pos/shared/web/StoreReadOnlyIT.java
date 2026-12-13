package com.medinasystems.pos.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.jayway.jsonpath.JsonPath;
import com.medinasystems.pos.TestcontainersConfiguration;
import com.medinasystems.pos.security.domain.AppUser;
import com.medinasystems.pos.security.infrastructure.AppUserRepository;
import com.medinasystems.pos.security.infrastructure.RoleRepository;
import com.medinasystems.pos.shared.CentralOnly;

/**
 * Covers IT-05 (read-only store) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": on a store, every
 * endpoint marked {@link CentralOnly} (catalog, prices, users, roles, organization, ...) answers 403 READ_ONLY_NODE,
 * while reads keep working and a user can still change the own password.
 *
 * <p>A store receives its ENDPOINT privileges from the central node. This store is not connected, so the test writes
 * those privileges itself, granted to the ADMIN role, as replication would: the 403 then comes from the read-only rule
 * and not from a missing privilege.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("store")
@TestPropertySource(properties = {
        "pos.node.number=1",
        "pos.node.central-url=http://central.invalid:8080",
        "pos.sync.initial-delay=1h"
})
class StoreReadOnlyIT {

    private static final String PASSWORD = "Store-Pass-123";
    private static final String SYNC_PREFIX = "/api/v1/sync/";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private RoleRepository roles;

    @Autowired
    private PasswordEncoder passwordEncoder;

    /** One method and path of a handler, with its path variables filled in. */
    private record Endpoint(String method, String pattern, String uri) {
    }

    @BeforeEach
    void replicateEndpointPrivileges() {
        List<Endpoint> endpoints = new ArrayList<>(centralOnlyEndpoints());
        endpoints.add(new Endpoint("GET", "/api/v1/products", "/api/v1/products"));
        endpoints.add(new Endpoint("GET", "/api/v1/categories", "/api/v1/categories"));
        for (Endpoint endpoint : endpoints) {
            String code = "IT05_" + endpoint.method() + "_" + Integer.toHexString(endpoint.pattern().hashCode());
            jdbc.update("""
                    INSERT INTO privilege (code, type, name, module, http_method, path_pattern,
                                           created_at, created_by, updated_at, updated_by)
                    VALUES (?, 'ENDPOINT', ?, 'test', ?, ?, now(), 'test', now(), 'test')
                    ON CONFLICT DO NOTHING""", code, code, endpoint.method(), endpoint.pattern());
        }
        jdbc.update("""
                INSERT INTO role_privilege (role_id, privilege_id)
                SELECT r.id, p.id FROM role r CROSS JOIN privilege p
                WHERE r.code = 'ADMIN' AND p.type = 'ENDPOINT'
                ON CONFLICT DO NOTHING""");
    }

    @Test
    @DisplayName("Finds the endpoints that change catalog, users and organization among the central-only ones")
    void centralOnlyEndpointsIncludeMasterData() {
        List<String> keys = centralOnlyEndpoints().stream().map(e -> e.method() + " " + e.pattern()).toList();

        assertThat(keys).contains(
                "POST /api/v1/products", "PUT /api/v1/products/{id}", "DELETE /api/v1/products/{id}",
                "POST /api/v1/categories", "POST /api/v1/taxes",
                "POST /api/v1/users", "PUT /api/v1/users/{id}", "PUT /api/v1/roles/{id}/privileges",
                "POST /api/v1/branches", "PUT /api/v1/branches/{id}");
    }

    @Test
    @DisplayName("Answers 403 READ_ONLY_NODE to every central-only endpoint, even for an administrator")
    void everyCentralOnlyEndpointIsReadOnly() throws Exception {
        String token = accessToken(newAdmin());
        List<String> notReadOnly = new ArrayList<>();

        for (Endpoint endpoint : userEndpoints(centralOnlyEndpoints())) {
            MvcResult result = mockMvc.perform(request(HttpMethod.valueOf(endpoint.method()), endpoint.uri())
                            .header(AUTHORIZATION, bearer(token))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andReturn();
            String body = result.getResponse().getContentAsString();
            if (result.getResponse().getStatus() != 403 || !body.contains("\"READ_ONLY_NODE\"")) {
                notReadOnly.add(endpoint.method() + " " + endpoint.uri() + " -> "
                        + result.getResponse().getStatus() + " " + body);
            }
        }

        assertThat(notReadOnly).isEmpty();
    }

    @Test
    @DisplayName("Refuses the central sync API on a store too: a store never serves another store")
    void syncApiIsRefused() throws Exception {
        List<Endpoint> sync = centralOnlyEndpoints().stream()
                .filter(endpoint -> endpoint.pattern().startsWith(SYNC_PREFIX))
                .toList();
        List<String> served = new ArrayList<>();

        for (Endpoint endpoint : sync) {
            int status = mockMvc.perform(request(HttpMethod.valueOf(endpoint.method()), endpoint.uri())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andReturn().getResponse().getStatus();
            if (status != 401 && status != 403) {
                served.add(endpoint.method() + " " + endpoint.uri() + " -> " + status);
            }
        }

        assertThat(sync).isNotEmpty();
        assertThat(served).isEmpty();
    }

    @Test
    @DisplayName("Sends the read-only answer as RFC 9457 problem details")
    void readOnlyAnswerIsProblemDetails() throws Exception {
        mockMvc.perform(post("/api/v1/products").header(AUTHORIZATION, bearer(accessToken(newAdmin())))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("READ_ONLY_NODE"))
                .andExpect(jsonPath("$.title").isNotEmpty());
    }

    @Test
    @DisplayName("Keeps reads working on the store: products and categories can be listed")
    void readsStillWork() throws Exception {
        String token = accessToken(newAdmin());

        mockMvc.perform(get("/api/v1/products").header(AUTHORIZATION, bearer(token))).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/categories").header(AUTHORIZATION, bearer(token))).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Lets a user change the own password on the store, the exception to the read-only rule")
    void ownPasswordChangeIsAllowed() throws Exception {
        String username = newAdmin();

        mockMvc.perform(post("/api/v1/me/password").header(AUTHORIZATION, bearer(accessToken(username)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"Store-New-Pass-456\"}"
                                .formatted(PASSWORD)))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"Store-New-Pass-456\"}".formatted(username)))
                .andExpect(status().isOk());
    }

    /**
     * The endpoints people call with their user token. The central sync API under {@value #SYNC_PREFIX} is called by
     * stores with a store token, so its own filter refuses it first (401 STORE_UNAUTHORIZED); see
     * {@link #syncApiIsRefused()}.
     */
    private static List<Endpoint> userEndpoints(List<Endpoint> endpoints) {
        return endpoints.stream().filter(endpoint -> !endpoint.pattern().startsWith(SYNC_PREFIX)).toList();
    }

    /** Every method and path of the handlers marked {@link CentralOnly}, as mapped on this node. */
    private List<Endpoint> centralOnlyEndpoints() {
        List<Endpoint> endpoints = new ArrayList<>();
        mappings.getHandlerMethods().forEach((RequestMappingInfo info, HandlerMethod handler) -> {
            if (!handler.hasMethodAnnotation(CentralOnly.class)
                    && !handler.getBeanType().isAnnotationPresent(CentralOnly.class)) {
                return;
            }
            for (String pattern : info.getPatternValues()) {
                if (!pattern.startsWith("/api/v1/")) {
                    continue;
                }
                for (RequestMethod method : info.getMethodsCondition().getMethods()) {
                    endpoints.add(new Endpoint(method.name(), pattern, pattern.replaceAll("\\{[^}]+}", "1")));
                }
            }
        });
        return endpoints;
    }

    /** A new active administrator of this store, who already changed the initial password. */
    private String newAdmin() {
        String username = "store-" + UUID.randomUUID().toString().substring(0, 8);
        String hash = passwordEncoder.encode(PASSWORD);
        AppUser user = new AppUser(username, hash, "Store Admin", null);
        user.changePassword(hash, Instant.now());
        user.addRole(roles.findByCode("ADMIN").orElseThrow());
        users.save(user);
        return username;
    }

    private String accessToken(String username) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
