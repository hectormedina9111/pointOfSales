package com.medinasystems.pos.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.medinasystems.pos.shared.CentralOnly;
import com.medinasystems.pos.support.Reply;
import com.medinasystems.pos.support.StoreNodeHarness;
import com.medinasystems.pos.support.TestData;

/**
 * Covers IT-05 (read-only store) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": on a connected
 * store, every endpoint marked {@link CentralOnly} (catalog, prices, users, roles, organization, ...) answers 403
 * READ_ONLY_NODE, while reads keep working and a user can still change the own password. The store got its users and
 * privileges by replication from the central node (see {@link StoreNodeHarness}).
 */
class StoreReadOnlyIT extends StoreNodeHarness {

    private static final String SYNC_PREFIX = "/api/v1/sync/";

    /** One method and path of a handler, with its path variables filled in. */
    private record Endpoint(String method, String pattern, String uri) {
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
    void everyCentralOnlyEndpointIsReadOnly() {
        List<String> notReadOnly = new ArrayList<>();

        for (Endpoint endpoint : userEndpoints()) {
            Reply reply = storeApi.send(endpoint.method(), endpoint.uri(), storeToken, "{}");
            if (reply.status() != 403 || !reply.body().contains("\"READ_ONLY_NODE\"")) {
                notReadOnly.add(endpoint.method() + " " + endpoint.uri() + " -> " + reply.status() + " " + reply.body());
            }
        }

        assertThat(notReadOnly).isEmpty();
    }

    @Test
    @DisplayName("Refuses the central sync API on a store too: a store never serves another store")
    void syncApiIsRefused() {
        List<Endpoint> sync = centralOnlyEndpoints().stream()
                .filter(endpoint -> endpoint.pattern().startsWith(SYNC_PREFIX))
                .toList();
        List<String> served = new ArrayList<>();

        for (Endpoint endpoint : sync) {
            int status = storeApi.send(endpoint.method(), endpoint.uri(), null, "{}").status();
            if (status != 401 && status != 403) {
                served.add(endpoint.method() + " " + endpoint.uri() + " -> " + status);
            }
        }

        assertThat(sync).isNotEmpty();
        assertThat(served).isEmpty();
    }

    @Test
    @DisplayName("Sends the read-only answer as RFC 9457 problem details")
    void readOnlyAnswerIsProblemDetails() {
        Reply reply = storeApi.post("/api/v1/products", storeToken, "{}");

        assertThat(reply.status()).isEqualTo(403);
        assertThat(reply.<String>read("$.code")).isEqualTo("READ_ONLY_NODE");
        assertThat(reply.<String>read("$.title")).isNotBlank();
        assertThat(reply.<Integer>read("$.status")).isEqualTo(403);
    }

    @Test
    @DisplayName("Keeps reads working on the store: the replicated products and categories can be listed")
    void readsStillWork() {
        Reply products = storeApi.get("/api/v1/products?size=100", storeToken).ok();

        assertThat(products.<List<Number>>read("$.content[*].id")).extracting(Number::longValue).contains(productId);
        storeApi.get("/api/v1/categories", storeToken).ok();
    }

    @Test
    @DisplayName("Lets a user change the own password on the store, the exception to the read-only rule")
    void ownPasswordChangeIsAllowed() {
        String cashier = users.withRoles(List.of(), List.of(branchId));
        syncStore();
        String token = storeApi.login(cashier);

        storeApi.post("/api/v1/me/password", token, """
                {"currentPassword":"%s","newPassword":"%s"}""".formatted(TestData.PASSWORD, TestData.NEW_PASSWORD))
                .ok();

        assertThat(storeApi.login(cashier, TestData.NEW_PASSWORD).status()).isEqualTo(200);
        assertThat(storeApi.login(cashier, TestData.PASSWORD).status()).isEqualTo(401);
    }

    /** The endpoints people call with their user token; the sync API has its own token (see syncApiIsRefused). */
    private static List<Endpoint> userEndpoints() {
        return centralOnlyEndpoints().stream().filter(endpoint -> !endpoint.pattern().startsWith(SYNC_PREFIX))
                .toList();
    }

    /** Every method and path of the handlers marked {@link CentralOnly}, as mapped on the store. */
    private static List<Endpoint> centralOnlyEndpoints() {
        List<Endpoint> endpoints = new ArrayList<>();
        store.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class).getHandlerMethods()
                .forEach((RequestMappingInfo info, HandlerMethod handler) -> {
                    if (!handler.hasMethodAnnotation(CentralOnly.class)
                            && !handler.getBeanType().isAnnotationPresent(CentralOnly.class)) {
                        return;
                    }
                    for (String pattern : info.getPatternValues()) {
                        if (!pattern.startsWith("/api/v1/")) {
                            continue;
                        }
                        for (RequestMethod method : info.getMethodsCondition().getMethods()) {
                            endpoints.add(new Endpoint(method.name(), pattern,
                                    pattern.replaceAll("\\{[^}]+}", "1")));
                        }
                    }
                });
        return endpoints;
    }
}
