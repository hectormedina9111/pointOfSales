package com.medinasystems.pos.security.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Covers UT-16 (user lockout and passwords) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class RoleTest {

    @Test
    @DisplayName("A new role holds no privileges")
    void newRoleHasNoPrivileges() {
        Role role = new Role("CASHIER", "Cashier", "Sells at the register");

        assertThat(role.getPrivileges()).isEmpty();
        assertThat(role.getCode()).isEqualTo("CASHIER");
    }

    @Test
    @DisplayName("Granting a privilege adds it to the role")
    void grantAddsPrivilege() {
        Role role = new Role("CASHIER", "Cashier", null);
        Privilege privilege = privilege(1L, "ENDPOINT_SALES_CREATE");

        role.grant(privilege);

        assertThat(role.getPrivileges()).containsExactly(privilege);
    }

    @Test
    @DisplayName("Granting the same privilege twice keeps a single grant")
    void grantingTwiceKeepsSingleGrant() {
        Role role = new Role("CASHIER", "Cashier", null);
        Privilege privilege = privilege(1L, "ENDPOINT_SALES_CREATE");

        role.grant(privilege);
        role.grant(privilege);

        assertThat(role.getPrivileges()).hasSize(1);
    }

    @Test
    @DisplayName("Replacing the privileges removes the previous ones")
    void replacePrivilegesRemovesPrevious() {
        Role role = new Role("CASHIER", "Cashier", null);
        Privilege old = privilege(1L, "ENDPOINT_SALES_CREATE");
        Privilege current = privilege(2L, "ENDPOINT_CASH_OPEN");
        role.grant(old);

        role.replacePrivileges(Set.of(current));

        assertThat(role.getPrivileges()).containsExactly(current);
    }

    @Test
    @DisplayName("Replacing the privileges with an empty set removes them all")
    void replacePrivilegesWithEmptySetRemovesAll() {
        Role role = new Role("CASHIER", "Cashier", null);
        role.grant(privilege(1L, "ENDPOINT_SALES_CREATE"));

        role.replacePrivileges(Set.of());

        assertThat(role.getPrivileges()).isEmpty();
    }

    @Test
    @DisplayName("Updating the role changes its name and description but not its code")
    void updateChangesNameAndDescriptionOnly() {
        Role role = new Role("CASHIER", "Cashier", "Old description");

        role.update("Head cashier", "New description");

        assertThat(role.getName()).isEqualTo("Head cashier");
        assertThat(role.getDescription()).isEqualTo("New description");
        assertThat(role.getCode()).isEqualTo("CASHIER");
    }

    @Test
    @DisplayName("The privileges of a role cannot be changed through the getter")
    void privilegesViewIsReadOnly() {
        Role role = new Role("CASHIER", "Cashier", null);

        assertThatThrownBy(() -> role.getPrivileges().add(privilege(1L, "ENDPOINT_SALES_CREATE")))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    private static Privilege privilege(long id, String code) {
        Privilege privilege = Privilege.catalog(PrivilegeType.ACTION, code, code, null, "sales");
        ReflectionTestUtils.setField(privilege, "id", id);
        return privilege;
    }
}
