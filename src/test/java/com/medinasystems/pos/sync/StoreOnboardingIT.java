package com.medinasystems.pos.sync;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.medinasystems.pos.PosApplication;
import com.medinasystems.pos.TestcontainersConfiguration;
import com.medinasystems.pos.support.NodeApi;
import com.medinasystems.pos.support.Reply;
import com.medinasystems.pos.support.TestData;
import com.medinasystems.pos.support.TestUsers;
import com.medinasystems.pos.sync.application.StoreConnector;
import com.medinasystems.pos.sync.application.StoreReplicator;
import com.medinasystems.pos.sync.application.SyncStatusService;
import com.medinasystems.pos.sync.application.SyncStatusView;

/**
 * Covers IT-13 (store onboarding) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": a new store sends
 * its connection request, an administrator of the central node rejects or approves it, and only an approved store gets
 * its identity and replicates.
 *
 * <p>A real store with its own database starts against the central node with no identity, as on its first day. The test
 * drives the store's connection service, the administrator uses the central API, and the store is checked through its
 * sync status and its own API. The store also asks on its own timer, at most every 30 seconds, so the test waits for each
 * answer instead of forcing it.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("central")
class StoreOnboardingIT {

    /** Not used by the store of the other tests that share this central context (node 2). */
    private static final int NODE_NUMBER = 4;
    private static final Duration ANSWER_TIMEOUT = Duration.ofSeconds(90);
    private static final PostgreSQLContainer STORE_DATABASE = new PostgreSQLContainer("postgres:17-alpine");

    private static ConfigurableApplicationContext store;

    @LocalServerPort
    private int centralPort;

    @Autowired
    private ApplicationContext central;

    @AfterAll
    static void stopStore() {
        if (store != null) {
            store.close();
        }
        STORE_DATABASE.stop();
    }

    @Test
    @DisplayName("A rejected store stays unconnected; asked again and approved, it connects and replicates")
    void storeConnectsOnlyAfterApproval() throws Exception {
        NodeApi centralApi = new NodeApi("http://localhost:" + centralPort);
        TestUsers users = TestUsers.of(central);
        String admin = users.admin();
        String adminToken = centralApi.login(admin);
        NodeApi storeApi = startUnconnectedStore();

        // 1. The store sends its request; the central node lists it as pending, with the store's verification code.
        connector().tick();
        String code = connector().view().verificationCode();
        long firstRequest = pendingRequest(centralApi, adminToken, code);

        // 2. Rejected: the store learns it, stays without identity, and nothing replicates.
        centralApi.post("/api/v1/store-connection-requests/" + firstRequest + "/reject", adminToken,
                "{\"reason\":\"Unknown server\"}").ok();
        awaitStatus("REJECTED");
        assertThat(connector().view().rejectReason()).isEqualTo("Unknown server");
        assertNotConnected(storeApi, admin);

        // 3. Asked again from the store's own screen, with a new code; approved for a new branch.
        connector().requestAgain();
        String newCode = connector().view().verificationCode();
        assertThat(newCode).isNotEqualTo(code);
        long secondRequest = pendingRequest(centralApi, adminToken, newCode);
        long branch = centralApi.post("/api/v1/branches", adminToken, """
                {"code":"%s","name":"Onboarding branch","countryId":%d,"allowNegativeStock":false,"active":true}"""
                .formatted(TestData.uniqueCode("ONB"), centralApi.get("/api/v1/countries", adminToken).ok()
                        .readLong("$.content[0].id"))).ok().readLong("$.id");
        String cashier = users.withRoles(List.of(TestData.ADMIN_ROLE), List.of(branch));
        Reply approved = centralApi.post("/api/v1/store-connection-requests/" + secondRequest + "/approve",
                adminToken, "{\"branchId\":%d}".formatted(branch)).ok();
        assertThat(approved.<String>read("$.status")).isEqualTo("APPROVED");

        // 4. The store collects its identity once, and only its first sync brings the central data.
        awaitStatus("CONNECTED");
        SyncStatusView identity = status();
        assertThat(identity.activated()).isTrue();
        assertThat(identity.nodeNumber()).isEqualTo(NODE_NUMBER);
        assertThat(identity.branchId()).isEqualTo(branch);
        assertThat(identity.idRangeStart()).isEqualTo(NODE_NUMBER * 1_000_000_000L + 1);
        assertThat(centralApi.get("/api/v1/store-connection-requests?status=COLLECTED&nodeNumber=" + NODE_NUMBER,
                adminToken).ok().<List<Number>>read("$.content[*].id")).extracting(Number::longValue)
                .contains(secondRequest);

        store.getBean(StoreReplicator.class).runCycle();
        assertThat(status().lastSyncError()).isNull();
        String storeToken = storeApi.login(cashier);
        assertThat(storeApi.get("/api/v1/branches/" + branch, storeToken).ok().<String>read("$.name"))
                .isEqualTo("Onboarding branch");
        assertThat(storeApi.get("/api/v1/taxes?size=100", storeToken).ok().<List<String>>read("$.content[*].code"))
                .contains(TestData.TAX);
    }

    private NodeApi startUnconnectedStore() {
        STORE_DATABASE.start();
        // Command-line arguments, because default properties lose against application.yml (POS_DB_URL and others).
        store = new SpringApplicationBuilder(PosApplication.class)
                .profiles("store")
                .run("--" + TestcontainersConfiguration.OWN_DATABASE + "=true",
                        "--spring.datasource.url=" + STORE_DATABASE.getJdbcUrl(),
                        "--spring.datasource.username=" + STORE_DATABASE.getUsername(),
                        "--spring.datasource.password=" + STORE_DATABASE.getPassword(),
                        "--server.port=0",
                        "--pos.node.number=" + NODE_NUMBER,
                        "--pos.node.central-url=http://localhost:" + centralPort,
                        "--pos.sync.initial-delay=1h");
        NodeApi storeApi = new NodeApi("http://localhost:" + store.getEnvironment().getProperty("local.server.port"));
        assertNotConnected(storeApi, null);
        return storeApi;
    }

    /** Asks the central node (through the store's connection service) until the request reaches the state. */
    private void awaitStatus(String expected) throws InterruptedException {
        Instant deadline = Instant.now().plus(ANSWER_TIMEOUT);
        while (!expected.equals(connector().view().status())) {
            assertThat(Instant.now()).as("store reached " + expected + ", last state " + connector().view())
                    .isBefore(deadline);
            connector().tick();
            Thread.sleep(1_000);
        }
    }

    /** No identity, and a sync cycle loads nothing: the central administrator cannot sign in on the store. */
    private void assertNotConnected(NodeApi storeApi, String centralUser) {
        store.getBean(StoreReplicator.class).runCycle();
        assertThat(status().activated()).isFalse();
        assertThat(status().snapshotCompletedAt()).isNull();
        if (centralUser != null) {
            assertThat(storeApi.login(centralUser, TestData.PASSWORD).status()).isEqualTo(401);
        }
    }

    /** The pending request of this store in the central list, found by the verification code the store shows. */
    private static long pendingRequest(NodeApi centralApi, String adminToken, String code) {
        Reply list = centralApi.get("/api/v1/store-connection-requests?status=PENDING&nodeNumber=" + NODE_NUMBER,
                adminToken).ok();
        List<Number> ids = list.read("$.content[?(@.verificationCode == '" + code + "')].id");
        assertThat(ids).as(list.body()).hasSize(1);
        return ids.getFirst().longValue();
    }

    private static StoreConnector connector() {
        return store.getBean(StoreConnector.class);
    }

    private static SyncStatusView status() {
        return store.getBean(SyncStatusService.class).status();
    }
}
