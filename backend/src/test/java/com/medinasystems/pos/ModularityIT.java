package com.medinasystems.pos;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/**
 * Covers IT-15 (modular architecture) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": Spring
 * Modulith checks that no module uses the internal classes of another one and that there are no cycles between modules.
 * If this test fails, the design is fixed, not the test (CLAUDE.md).
 */
class ModularityIT {

    private static final ApplicationModules MODULES = ApplicationModules.of(PosApplication.class);

    @Test
    @DisplayName("No module uses another module's internal classes, and modules have no cycles")
    void modulesRespectTheirBoundaries() {
        MODULES.verify();
    }

    @Test
    @DisplayName("Finds the modules of the plan, one root package each")
    void findsThePlannedModules() {
        assertThat(MODULES.stream().map(module -> module.getIdentifier().toString()))
                .contains("shared", "security", "organization", "catalog", "pricing", "customer", "sales", "cash",
                        "inventory", "sync", "audit");
    }
}
