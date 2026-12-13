package com.medinasystems.pos.cash.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-15 (cash count and register rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class CountLineTest {

    @Test
    @DisplayName("Keeps the method, expected amount, counted amount and difference as given")
    void keepsAllFields() {
        CountLine line = new CountLine("CASH", new BigDecimal("154.50"), new BigDecimal("150.00"),
                new BigDecimal("-4.50"));

        assertThat(line.method()).isEqualTo("CASH");
        assertThat(line.expected()).isEqualTo(new BigDecimal("154.50"));
        assertThat(line.counted()).isEqualTo(new BigDecimal("150.00"));
        assertThat(line.difference()).isEqualTo(new BigDecimal("-4.50"));
    }

    @Test
    @DisplayName("Two lines with the same values are equal, and a different difference makes them unequal")
    void equalityFollowsValues() {
        CountLine line = new CountLine("CASH", new BigDecimal("154.50"), new BigDecimal("150.00"),
                new BigDecimal("-4.50"));
        CountLine same = new CountLine("CASH", new BigDecimal("154.50"), new BigDecimal("150.00"),
                new BigDecimal("-4.50"));
        CountLine other = new CountLine("CASH", new BigDecimal("154.50"), new BigDecimal("150.00"),
                new BigDecimal("-4.00"));

        assertThat(line).isEqualTo(same).hasSameHashCodeAs(same).isNotEqualTo(other);
    }
}
