package com.medinasystems.pos.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-20 (equipment attribute validation) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class AttributeDataTypeTest {

    @Test
    @DisplayName("Defines the four characteristic types the template accepts")
    void definesTheFourTypes() {
        assertThat(AttributeDataType.values()).containsExactly(
                AttributeDataType.TEXT, AttributeDataType.NUMBER, AttributeDataType.DATE, AttributeDataType.LIST);
    }
}
