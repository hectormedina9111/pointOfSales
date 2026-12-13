package com.medinasystems.pos.security.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-16 (user lockout and passwords) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class PrivilegeTest {

    private static final String MODULE = "sales";

    @Test
    @DisplayName("An endpoint privilege keeps its HTTP method and path and is active")
    void endpointPrivilegeKeepsMethodAndPath() {
        Privilege privilege = Privilege.endpoint("SALES_CREATE", "POST", "/api/v1/sales", "Create sale", MODULE);

        assertThat(privilege.getType()).isEqualTo(PrivilegeType.ENDPOINT);
        assertThat(privilege.getHttpMethod()).isEqualTo("POST");
        assertThat(privilege.getPathPattern()).isEqualTo("/api/v1/sales");
        assertThat(privilege.getModule()).isEqualTo(MODULE);
        assertThat(privilege.isActive()).isTrue();
    }

    @Test
    @DisplayName("A catalog privilege cannot be an endpoint")
    void catalogRejectsEndpointType() {
        assertThatThrownBy(() -> Privilege.catalog(PrivilegeType.ENDPOINT, "SALES_CREATE", "Create sale", null, MODULE))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("privilege.endpoint.read_only"));
    }

    @Test
    @DisplayName("A menu or action privilege is created active with its type")
    void catalogCreatesMenuAndActionPrivileges() {
        Privilege menu = Privilege.catalog(PrivilegeType.MENU, "MENU_SALES", "Sales", null, MODULE);
        Privilege action = Privilege.catalog(PrivilegeType.ACTION, "ACTION_SALE_PRICE_OVERRIDE", "Change price",
                "Allows a price change", MODULE);

        assertThat(menu.getType()).isEqualTo(PrivilegeType.MENU);
        assertThat(menu.isActive()).isTrue();
        assertThat(action.getType()).isEqualTo(PrivilegeType.ACTION);
        assertThat(action.getDescription()).isEqualTo("Allows a price change");
    }

    @Test
    @DisplayName("A menu privilege accepts a menu parent and stores the placement")
    void menuAcceptsMenuParent() {
        Privilege menu = menu(1L, "MENU_CASH");
        Privilege child = menu(2L, "MENU_CASH_CLOSE");

        child.update("Close cash", null, menu, "/cash/close", "lock", 7, true);

        assertThat(child.getParent()).isSameAs(menu);
        assertThat(child.getFrontendRoute()).isEqualTo("/cash/close");
        assertThat(child.getIcon()).isEqualTo("lock");
        assertThat(child.getSortOrder()).isEqualTo((short) 7);
        assertThat(child.getName()).isEqualTo("Close cash");
    }

    @Test
    @DisplayName("A menu privilege can be moved to the top level by removing its parent")
    void menuParentCanBeRemoved() {
        Privilege child = menu(2L, "MENU_CASH_CLOSE");
        child.update("Close cash", null, menu(1L, "MENU_CASH"), "/cash/close", null, 1, true);

        child.update("Close cash", null, null, "/cash/close", null, 1, true);

        assertThat(child.getParent()).isNull();
    }

    @Test
    @DisplayName("A menu parent must be a menu privilege")
    void parentMustBeMenu() {
        Privilege child = menu(2L, "MENU_CASH_CLOSE");
        Privilege action = Privilege.catalog(PrivilegeType.ACTION, "ACTION_CASH_CLOSE", "Close", null, MODULE);
        ReflectionTestUtils.setField(action, "id", 3L);

        assertThatThrownBy(() -> child.update("Close cash", null, action, null, null, 1, true))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("privilege.parent.invalid"));
    }

    @Test
    @DisplayName("A menu privilege cannot be its own parent")
    void menuCannotBeItsOwnParent() {
        Privilege menu = menu(1L, "MENU_CASH");

        assertThatThrownBy(() -> menu.update("Cash", null, menu, null, null, 1, true))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("privilege.parent.invalid"));
    }

    @Test
    @DisplayName("An endpoint privilege changes only name, description and active; placement is ignored")
    void endpointUpdateIgnoresPlacement() {
        Privilege endpoint = Privilege.endpoint("SALES_CREATE", "POST", "/api/v1/sales", "Create sale", MODULE);
        Privilege actionParent = Privilege.catalog(PrivilegeType.ACTION, "ACTION_X", "Action", null, MODULE);
        ReflectionTestUtils.setField(actionParent, "id", 9L);

        endpoint.update("Register sale", "Creates a sale", actionParent, "/route", "icon", 3, false);

        assertThat(endpoint.getName()).isEqualTo("Register sale");
        assertThat(endpoint.getDescription()).isEqualTo("Creates a sale");
        assertThat(endpoint.isActive()).isFalse();
        assertThat(endpoint.getParent()).isNull();
        assertThat(endpoint.getFrontendRoute()).isNull();
        assertThat(endpoint.getIcon()).isNull();
        assertThat(endpoint.getSortOrder()).isZero();
        assertThat(endpoint.getHttpMethod()).isEqualTo("POST");
    }

    private static Privilege menu(long id, String code) {
        Privilege privilege = Privilege.catalog(PrivilegeType.MENU, code, code, null, MODULE);
        ReflectionTestUtils.setField(privilege, "id", id);
        return privilege;
    }
}
