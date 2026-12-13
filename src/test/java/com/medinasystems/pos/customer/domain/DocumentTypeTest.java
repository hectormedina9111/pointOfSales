package com.medinasystems.pos.customer.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-18 (customer rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class DocumentTypeTest {

    @Test
    @DisplayName("Has the four document codes allowed by the customer table")
    void hasTheCodesAllowedByTheTable() {
        assertThat(DocumentType.values()).containsExactly(DocumentType.RTN, DocumentType.DNI,
                DocumentType.PASSPORT, DocumentType.NONE);
    }
}
