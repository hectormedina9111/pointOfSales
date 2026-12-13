package com.medinasystems.pos.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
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
import com.medinasystems.pos.sync.application.StoreConnector;
import com.medinasystems.pos.sync.application.StoreReplicator;
import com.medinasystems.pos.sync.application.SyncStatusService;
import com.medinasystems.pos.sync.application.SyncStatusView;
import com.medinasystems.pos.sync.infrastructure.SyncOutboxRepository;

/**
 * Two real nodes for the integration tests that need a working store: the central node is the test's own context, on a
 * random port, and a store with its own PostgreSQL database is started against it once and shared by every subclass.
 *
 * <p>Everything is set up the way people and nodes do it, through the API and the services, never by writing rows:
 * <ol>
 * <li>On the central node, an administrator creates a branch, a product of {@link TestData#PRICE} with ISV 15 % and a
 * cash register, and gets assigned to the branch.</li>
 * <li>The store starts with no identity and sends its connection request; the administrator approves it for the branch;
 * the store collects its identity and adjusts its id range.</li>
 * <li>The store's first sync loads the central data, the administrator signs in on the store and opens a cash
 * session.</li>
 * </ol>
 *
 * <p>The store is not closed after a test class: the next subclass reuses it, and it ends with the test JVM (its
 * database container is removed by Testcontainers then).
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("central")
public abstract class StoreNodeHarness {

    protected static final int STORE_NODE_NUMBER = 2;

    private static final PostgreSQLContainer STORE_DATABASE = new PostgreSQLContainer("postgres:17-alpine");
    private static final Duration CONNECTION_TIMEOUT = Duration.ofSeconds(90);

    protected static ConfigurableApplicationContext store;
    protected static NodeApi centralApi;
    protected static NodeApi storeApi;
    protected static TestUsers users;

    /** The administrator, assigned to the store's branch, and the access tokens of each node. */
    protected static String admin;
    protected static String centralToken;
    protected static String storeToken;

    protected static long countryId;
    protected static long taxId;
    protected static long branchId;
    protected static long productId;
    protected static long cashRegisterId;
    protected static long storeNodeId;
    protected static long cashSessionId;

    @LocalServerPort
    private int centralPort;

    @Autowired
    private ApplicationContext central;

    @BeforeEach
    void startConnectedStore() throws Exception {
        if (store != null) {
            return;
        }
        centralApi = new NodeApi("http://localhost:" + centralPort);
        users = TestUsers.of(central);
        admin = users.admin();
        centralToken = centralApi.login(admin);

        countryId = centralApi.get("/api/v1/countries", centralToken).ok().readLong("$.content[0].id");
        taxId = centralApi.get("/api/v1/taxes?size=100", centralToken).ok()
                .<List<Number>>read("$.content[?(@.code == '" + TestData.TAX + "')].id").getFirst().longValue();
        long unitId = centralApi.get("/api/v1/units-of-measure?size=100", centralToken).ok()
                .<List<Number>>read("$.content[?(@.code == '" + TestData.UNIT + "')].id").getFirst().longValue();
        branchId = createBranch("HARN", true);
        productId = centralApi.post("/api/v1/products", centralToken, """
                {"sku":"HARN-001","name":"Harness product","taxId":%d,"unitOfMeasureId":%d,"salePrice":%s,
                 "cost":50.00,"productType":"GOOD","tracksInventory":true,"serialMode":"NONE"}"""
                .formatted(taxId, unitId, TestData.PRICE)).ok().readLong("$.id");
        centralApi.put("/api/v1/products/" + productId + "/taxes", centralToken,
                "[{\"countryId\":%d,\"taxId\":%d}]".formatted(countryId, taxId)).ok();
        cashRegisterId = createCashRegister(branchId, "HARN-001-");
        users.assignBranches(admin, List.of(branchId));

        startStore();
        connectStore();
        syncStore();

        storeToken = storeApi.login(admin);
        cashSessionId = storeApi.post("/api/v1/cash-sessions", storeToken, """
                {"cashRegisterId":%d,"openingAmount":0}""".formatted(cashRegisterId)).ok().readLong("$.id");
    }

    /** One sync cycle of the store (upload, download, heartbeat), which must end without an error. */
    protected static void syncStore() {
        store.getBean(StoreReplicator.class).runCycle();
        SyncStatusView status = store.getBean(SyncStatusService.class).status();
        assertThat(status.lastSyncError()).as("store sync error").isNull();
        assertThat(status.snapshotCompletedAt()).isNotNull();
    }

    /** A branch created on the central node by the administrator. */
    protected static long createBranch(String codePrefix, boolean allowNegativeStock) {
        return centralApi.post("/api/v1/branches", centralToken, """
                {"code":"%s","name":"Branch %s","countryId":%d,"allowNegativeStock":%s,"active":true}"""
                .formatted(TestData.uniqueCode(codePrefix), codePrefix, countryId, allowNegativeStock))
                .ok().readLong("$.id");
    }

    /** A cash register created on the central node by the administrator. */
    protected static long createCashRegister(long branch, String receiptPrefix) {
        return centralApi.post("/api/v1/cash-registers", centralToken, """
                {"branchId":%d,"code":"%s","name":"Register","receiptPrefix":"%s"}"""
                .formatted(branch, TestData.uniqueCode("R").substring(0, 4), receiptPrefix)).ok().readLong("$.id");
    }

    /** Charges a sale of {@code quantity} units of the harness product, paid in cash. */
    protected static Reply checkout(String quantity, String cashAmount, String amountReceived) {
        return checkout(quantity, cashAmount, amountReceived, UUID.randomUUID().toString());
    }

    protected static Reply checkout(String quantity, String cashAmount, String amountReceived, String idempotencyKey) {
        return storeApi.post("/api/v1/sales", storeToken, """
                {"lines":[{"productId":%d,"quantity":%s}],
                 "payments":[{"paymentMethodCode":"%s","amount":%s,"amountReceived":%s}],
                 "idempotencyKey":"%s"}""".formatted(productId, quantity, TestData.CASH, cashAmount, amountReceived,
                idempotencyKey));
    }

    /** Stock of the harness product in the store's branch, as the inventory screen shows it. */
    protected static BigDecimal storeStock() {
        Reply item = storeApi.get("/api/v1/inventory/" + productId + "/branches/" + branchId, storeToken);
        return item.status() == 404 ? BigDecimal.ZERO : item.ok().readMoney("$.quantity");
    }

    /** Documents the store has not uploaded to the central node yet. */
    protected static int pendingUploads() {
        return store.getBean(SyncOutboxRepository.class).findPending(10_000).size();
    }

    private void startStore() {
        STORE_DATABASE.start();
        // Command-line arguments, because default properties lose against application.yml (POS_DB_URL and others).
        store = new SpringApplicationBuilder(PosApplication.class)
                .profiles("store")
                .run("--" + TestcontainersConfiguration.OWN_DATABASE + "=true",
                        "--spring.datasource.url=" + STORE_DATABASE.getJdbcUrl(),
                        "--spring.datasource.username=" + STORE_DATABASE.getUsername(),
                        "--spring.datasource.password=" + STORE_DATABASE.getPassword(),
                        "--server.port=0",
                        "--pos.node.number=" + STORE_NODE_NUMBER,
                        "--pos.node.central-url=" + centralApi.baseUrl(),
                        "--pos.sync.initial-delay=1h",
                        // Lets a test count what Hibernate loaded (IT-09 checks that paging happens in the database).
                        "--spring.jpa.properties.hibernate.generate_statistics=true");
        storeApi = new NodeApi("http://localhost:" + store.getEnvironment().getProperty("local.server.port"));
    }

    /** The store's connection request, approved by the administrator for the harness branch. */
    private void connectStore() throws InterruptedException {
        StoreConnector connector = store.getBean(StoreConnector.class);
        connector.tick();
        String code = connector.view().verificationCode();
        long requestId = centralApi.get("/api/v1/store-connection-requests?status=PENDING&nodeNumber="
                + STORE_NODE_NUMBER, centralToken).ok()
                .<List<Number>>read("$.content[?(@.verificationCode == '" + code + "')].id").getFirst().longValue();
        centralApi.post("/api/v1/store-connection-requests/" + requestId + "/approve", centralToken,
                "{\"branchId\":%d}".formatted(branchId)).ok();
        awaitConnected(connector);
        storeNodeId = store.getBean(SyncStatusService.class).status().storeNodeId();
    }

    /** The store asks about its request on its own timer too; this waits until it collected its identity. */
    protected static void awaitConnected(StoreConnector connector) throws InterruptedException {
        Instant deadline = Instant.now().plus(CONNECTION_TIMEOUT);
        while (!"CONNECTED".equals(connector.view().status())) {
            assertThat(Instant.now()).as("store connected in time, last state " + connector.view())
                    .isBefore(deadline);
            connector.tick();
            Thread.sleep(1_000);
        }
    }
}
