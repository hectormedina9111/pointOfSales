package com.medinasystems.pos.sync.web;

import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.medinasystems.pos.TestcontainersConfiguration;
import com.medinasystems.pos.security.domain.AppUser;
import com.medinasystems.pos.security.infrastructure.AppUserRepository;
import com.medinasystems.pos.security.infrastructure.RoleRepository;

/**
 * Covers IT-06 (visibility per node) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": a store sees
 * only the branch the central node assigned to it (store_identity.branch_id), and only users assigned to that branch in
 * user_branch can sign in there.
 *
 * <p>The store is not connected to a real central node. The test writes what the connection and the replication would
 * leave in its database: the store identity with its branch, two branches with a cash register each, and the ENDPOINT
 * privileges of the ADMIN role.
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
class NodeVisibilityIT {

    private static final String PASSWORD = "Visibility-Pass-123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private RoleRepository roles;

    @Autowired
    private PasswordEncoder passwordEncoder;

    /** The branch the central node assigned to this store. */
    private long storeBranch;

    /** Another branch of the company, replicated to the store but not its own. */
    private long otherBranch;

    private long storeRegister;
    private long otherRegister;

    @BeforeEach
    void connectStoreToItsBranch() {
        Long existing = jdbc.query("SELECT branch_id FROM store_identity ORDER BY id LIMIT 1",
                rs -> rs.next() ? rs.getLong(1) : null);
        if (existing != null) {
            storeBranch = existing;
            otherBranch = jdbc.queryForObject("SELECT id FROM branch WHERE code = 'IT06-B'", Long.class);
            storeRegister = registerOf(storeBranch);
            otherRegister = registerOf(otherBranch);
            return;
        }
        long country = jdbc.queryForObject("""
                INSERT INTO country (iso_code, name, currency, time_zone, tax_id_label, fiscal_provider,
                                     created_at, created_by, updated_at, updated_by)
                VALUES ('HN', 'Honduras', 'HNL', 'America/Tegucigalpa', 'RTN', 'HN_SAR',
                        now(), 'test', now(), 'test')
                ON CONFLICT (iso_code) DO UPDATE SET name = EXCLUDED.name
                RETURNING id""", Long.class);
        long company = jdbc.queryForObject("""
                INSERT INTO company (legal_name, tax_id, created_at, created_by, updated_at, updated_by)
                VALUES ('Test Company', '08019999999999', now(), 'test', now(), 'test')
                RETURNING id""", Long.class);
        storeBranch = insertBranch(company, country, "IT06-A", "Store branch");
        otherBranch = insertBranch(company, country, "IT06-B", "Other branch");
        storeRegister = insertRegister(storeBranch);
        otherRegister = insertRegister(otherBranch);
        jdbc.update("""
                INSERT INTO store_identity (store_node_id, node_number, branch_id, id_range_start, id_range_end,
                                            central_url, store_token, activated_at, snapshot_completed_at,
                                            created_at, created_by, updated_at, updated_by)
                VALUES (1, 1, ?, 1000000001, 1999999999, 'http://central.invalid:8080', 'test-store-token',
                        now(), now(), now(), 'test', now(), 'test')""", storeBranch);
        for (String[] endpoint : new String[][] {
                {"GET", "/api/v1/branches"}, {"GET", "/api/v1/branches/{id}"},
                {"GET", "/api/v1/cash-registers"}, {"GET", "/api/v1/cash-registers/{id}"}}) {
            jdbc.update("""
                    INSERT INTO privilege (code, type, name, module, http_method, path_pattern,
                                           created_at, created_by, updated_at, updated_by)
                    VALUES (?, 'ENDPOINT', ?, 'test', ?, ?, now(), 'test', now(), 'test')
                    ON CONFLICT DO NOTHING""",
                    "IT06_" + endpoint[0] + "_" + Integer.toHexString(endpoint[1].hashCode()), endpoint[1],
                    endpoint[0], endpoint[1]);
        }
        jdbc.update("""
                INSERT INTO role_privilege (role_id, privilege_id)
                SELECT r.id, p.id FROM role r CROSS JOIN privilege p
                WHERE r.code = 'ADMIN' AND p.type = 'ENDPOINT'
                ON CONFLICT DO NOTHING""");
    }

    @Test
    @DisplayName("Lists only the branch of the store, and hides the other branch as if it did not exist")
    void storeSeesOnlyItsBranch() throws Exception {
        String token = accessToken(newUser(Set.of(storeBranch)));

        mockMvc.perform(get("/api/v1/branches").header(AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(storeBranch));
        mockMvc.perform(get("/api/v1/branches/{id}", storeBranch).header(AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/branches/{id}", otherBranch).header(AUTHORIZATION, bearer(token)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Filters the data of other modules by the store branch too: only its own cash registers")
    void otherModulesFilterByTheStoreBranch() throws Exception {
        String token = accessToken(newUser(Set.of(storeBranch)));

        mockMvc.perform(get("/api/v1/cash-registers").header(AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].branchId").value(org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.is((int) storeBranch))))
                .andExpect(jsonPath("$.content[?(@.id == %d)]".formatted(storeRegister)).isNotEmpty());
        mockMvc.perform(get("/api/v1/cash-registers").param("branchId", String.valueOf(otherBranch))
                        .header(AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());
        mockMvc.perform(get("/api/v1/cash-registers/{id}", otherRegister).header(AUTHORIZATION, bearer(token)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Lets in a user assigned to the store branch, even one who also has other branches")
    void userOfTheBranchCanSignIn() throws Exception {
        login(newUser(Set.of(storeBranch)), PASSWORD).andExpect(status().isOk());
        login(newUser(Set.of(storeBranch, otherBranch)), PASSWORD).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Refuses with 403 STORE_BRANCH_NOT_ALLOWED a user of another branch or of no branch")
    void userOfAnotherBranchIsRefused() throws Exception {
        login(newUser(Set.of(otherBranch)), PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("STORE_BRANCH_NOT_ALLOWED"));
        login(newUser(Set.of()), PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("STORE_BRANCH_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("Checks the branch only after the password, so a wrong password reveals nothing about the store")
    void wrongPasswordDoesNotRevealTheBranchRule() throws Exception {
        login(newUser(Set.of(otherBranch)), "Wrong-Pass-999")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    private long insertBranch(long company, long country, String code, String name) {
        return jdbc.queryForObject("""
                INSERT INTO branch (company_id, code, name, country_id, created_at, created_by, updated_at, updated_by)
                VALUES (?, ?, ?, ?, now(), 'test', now(), 'test')
                RETURNING id""", Long.class, company, code, name, country);
    }

    private long insertRegister(long branch) {
        return jdbc.queryForObject("""
                INSERT INTO cash_register (branch_id, code, name, receipt_prefix,
                                           created_at, created_by, updated_at, updated_by)
                VALUES (?, '001', 'Register', 'REC-001-', now(), 'test', now(), 'test')
                RETURNING id""", Long.class, branch);
    }

    private long registerOf(long branch) {
        return jdbc.queryForObject("SELECT id FROM cash_register WHERE branch_id = ?", Long.class, branch);
    }

    /** A new active administrator assigned to the given branches, who already changed the initial password. */
    private String newUser(Set<Long> branches) {
        String username = "vis-" + UUID.randomUUID().toString().substring(0, 8);
        String hash = passwordEncoder.encode(PASSWORD);
        AppUser user = new AppUser(username, hash, "Visibility User", null);
        user.changePassword(hash, Instant.now());
        user.addRole(roles.findByCode("ADMIN").orElseThrow());
        user.assignBranches(branches);
        users.save(user);
        return username;
    }

    private ResultActions login(String username, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password)));
    }

    private String accessToken(String username) throws Exception {
        return JsonPath.read(login(username, PASSWORD).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
