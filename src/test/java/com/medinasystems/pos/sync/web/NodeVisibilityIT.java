package com.medinasystems.pos.sync.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.medinasystems.pos.support.Reply;
import com.medinasystems.pos.support.StoreNodeHarness;
import com.medinasystems.pos.support.TestData;

/**
 * Covers IT-06 (visibility per node) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": a store sees
 * only the branch the central node assigned to it, and only users assigned to that branch can sign in there.
 *
 * <p>The central administrator creates a second branch with its own cash register and users of each kind; the store
 * receives all of them by replication (see {@link StoreNodeHarness}).
 */
class NodeVisibilityIT extends StoreNodeHarness {

    private static long otherBranch;
    private static long otherRegister;
    private static String storeUser;
    private static String bothBranchesUser;
    private static String otherBranchUser;
    private static String noBranchUser;

    @BeforeEach
    void replicateAnotherBranch() {
        if (otherBranch != 0) {
            return;
        }
        otherBranch = createBranch("OTHR", false);
        otherRegister = createCashRegister(otherBranch, "OTHR-001-");
        List<String> admin = List.of(TestData.ADMIN_ROLE);
        storeUser = users.withRoles(admin, List.of(branchId));
        bothBranchesUser = users.withRoles(admin, List.of(branchId, otherBranch));
        otherBranchUser = users.withRoles(admin, List.of(otherBranch));
        noBranchUser = users.withRoles(admin, List.of());
        syncStore();
    }

    @Test
    @DisplayName("Lists only the branch of the store, and hides the other branch as if it did not exist")
    void storeSeesOnlyItsBranch() {
        String token = storeApi.login(storeUser);

        Reply branches = storeApi.get("/api/v1/branches?size=100", token).ok();

        assertThat(branches.<List<Number>>read("$.content[*].id")).extracting(Number::longValue)
                .containsExactly(branchId);
        storeApi.get("/api/v1/branches/" + branchId, token).ok();
        assertThat(storeApi.get("/api/v1/branches/" + otherBranch, token).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("The central node, instead, sees both branches")
    void centralSeesEveryBranch() {
        Reply branches = centralApi.get("/api/v1/branches?size=500", centralToken).ok();

        assertThat(branches.<List<Number>>read("$.content[*].id")).extracting(Number::longValue)
                .contains(branchId, otherBranch);
    }

    @Test
    @DisplayName("Filters the data of other modules by the store branch too: only its own cash registers")
    void otherModulesFilterByTheStoreBranch() {
        String token = storeApi.login(storeUser);

        Reply registers = storeApi.get("/api/v1/cash-registers?size=100", token).ok();
        Reply otherBranchRegisters = storeApi.get("/api/v1/cash-registers?branchId=" + otherBranch, token).ok();

        assertThat(registers.<List<Number>>read("$.content[*].branchId")).extracting(Number::longValue)
                .containsOnly(branchId);
        assertThat(registers.<List<Number>>read("$.content[*].id")).extracting(Number::longValue)
                .contains(cashRegisterId);
        assertThat(otherBranchRegisters.<List<Object>>read("$.content")).isEmpty();
        assertThat(storeApi.get("/api/v1/cash-registers/" + otherRegister, token).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("Lets in a user assigned to the store branch, even one who also has other branches")
    void userOfTheBranchCanSignIn() {
        assertThat(storeApi.login(storeUser, TestData.PASSWORD).status()).isEqualTo(200);
        assertThat(storeApi.login(bothBranchesUser, TestData.PASSWORD).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Refuses with 403 STORE_BRANCH_NOT_ALLOWED a user of another branch or of no branch")
    void userOfAnotherBranchIsRefused() {
        Reply other = storeApi.login(otherBranchUser, TestData.PASSWORD);
        Reply none = storeApi.login(noBranchUser, TestData.PASSWORD);

        assertThat(other.status()).isEqualTo(403);
        assertThat(other.<String>read("$.code")).isEqualTo("STORE_BRANCH_NOT_ALLOWED");
        assertThat(none.status()).isEqualTo(403);
        assertThat(none.<String>read("$.code")).isEqualTo("STORE_BRANCH_NOT_ALLOWED");
    }

    @Test
    @DisplayName("Checks the branch only after the password, so a wrong password reveals nothing about the store")
    void wrongPasswordDoesNotRevealTheBranchRule() {
        Reply reply = storeApi.login(otherBranchUser, TestData.WRONG_PASSWORD);

        assertThat(reply.status()).isEqualTo(401);
        assertThat(reply.<String>read("$.code")).isEqualTo("INVALID_CREDENTIALS");
    }
}
