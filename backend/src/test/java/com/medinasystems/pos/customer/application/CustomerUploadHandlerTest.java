package com.medinasystems.pos.customer.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import com.medinasystems.pos.pricing.PriceListDirectory;
import com.medinasystems.pos.sync.StoreIdRanges;
import com.medinasystems.pos.sync.UploadOutcome;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Covers UT-10 (id range per store) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
@ExtendWith(MockitoExtension.class)
class CustomerUploadHandlerTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final long STORE_NODE_ID = 1L;
    private static final long BRANCH_ID = 10L;
    /** A central id: it is never inside a store range. */
    private static final long CENTRAL_ID = 5L;

    @Mock
    private JdbcTemplate jdbc;
    @Mock
    private PriceListDirectory priceLists;
    @Mock
    private StoreIdRanges ranges;

    private CustomerUploadHandler handler;

    @BeforeEach
    void setUp() {
        handler = new CustomerUploadHandler(jdbc, priceLists, ranges);
    }

    @Test
    @DisplayName("Rejects a customer whose id is outside the store range and writes nothing")
    void rejectsCustomerIdOutsideStoreRange() {
        when(ranges.contains(STORE_NODE_ID, CENTRAL_ID)).thenReturn(false);

        UploadOutcome outcome = handler.apply(STORE_NODE_ID, BRANCH_ID, validPayload(CENTRAL_ID));

        assertThat(outcome.status()).isEqualTo(UploadOutcome.Status.REJECTED);
        assertThat(outcome.code()).isEqualTo("ID_OUT_OF_RANGE");
        verifyNoInteractions(jdbc, priceLists);
    }

    /** A minimal CUSTOMER_CREATED payload: a person with no document, so every field the handler reads is present. */
    private static JsonNode validPayload(long id) {
        return JSON.readTree("""
                {"id": %d, "customerType": "PERSON", "documentType": "NONE", "firstName": "Ana",
                 "lastName": "Lopez", "active": true, "createdAt": "2026-12-12T15:00:00Z", "createdBy": "cashier",
                 "updatedAt": "2026-12-12T15:00:00Z", "updatedBy": "cashier", "version": 1}
                """.formatted(id));
    }
}
