package com.medinasystems.pos.sales.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.medinasystems.pos.support.Reply;
import com.medinasystems.pos.support.StoreNodeHarness;
import com.medinasystems.pos.support.TestData;
import com.medinasystems.pos.sales.domain.Sale;

import jakarta.persistence.EntityManagerFactory;

/**
 * Covers IT-09 (paging and filters) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": the list of
 * sales and orders pages, filters and sorts in the database, not in memory. Twelve sales of 3 to 14 units (345.00 to
 * 1610.00) are made once on a store; the other tests that share the store only sell 1 or 2 units, so a minimum total
 * of 300.00 isolates these twelve.
 */
class SaleListIT extends StoreNodeHarness {

    private static final int SALES = 12;
    private static final String OURS = "minTotal=300";
    private static boolean created;

    @BeforeEach
    void createSales() {
        if (created) {
            return;
        }
        for (int units = 3; units < 3 + SALES; units++) {
            String total = new BigDecimal(TestData.PRICE).multiply(BigDecimal.valueOf(units)).toPlainString();
            checkout(String.valueOf(units), total, total).ok();
        }
        created = true;
    }

    @Test
    @DisplayName("Pages the filtered list: page size, page number, total elements and total pages")
    void pagesTheList() {
        Reply first = list("/api/v1/sales?" + OURS + "&size=5&page=0");
        Reply last = list("/api/v1/sales?" + OURS + "&size=5&page=2");

        assertThat(first.<List<Object>>read("$.content")).hasSize(5);
        assertThat(first.<Number>read("$.totalElements").longValue()).isEqualTo(SALES);
        assertThat(first.<Integer>read("$.totalPages")).isEqualTo(3);
        assertThat(last.<List<Object>>read("$.content")).hasSize(2);
        assertThat(last.<Integer>read("$.page")).isEqualTo(2);
    }

    @Test
    @DisplayName("Filters by total range and by type, and counts only what matches")
    void filtersByTotalAndType() {
        Reply range = list("/api/v1/sales?minTotal=500&maxTotal=1000&size=50");
        Reply returns = list("/api/v1/sales?" + OURS + "&type=RETURN&size=50");

        // 5 to 8 units: 575.00, 690.00, 805.00 and 920.00.
        assertThat(range.<List<Number>>read("$.content[*].total"))
                .extracting(value -> new BigDecimal(value.toString()))
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactlyInAnyOrder(new BigDecimal("575.00"), new BigDecimal("690.00"),
                        new BigDecimal("805.00"), new BigDecimal("920.00"));
        assertThat(range.<Number>read("$.totalElements").longValue()).isEqualTo(4);
        assertThat(returns.<Number>read("$.totalElements").longValue()).isZero();
    }

    @Test
    @DisplayName("Sorts by total in both directions across pages")
    void sortsByTotal() {
        Reply ascending = list("/api/v1/sales?" + OURS + "&sort=total,asc&size=3");
        Reply descending = list("/api/v1/sales?" + OURS + "&sort=total,desc&size=3");

        assertThat(totals(ascending)).usingElementComparator(BigDecimal::compareTo).containsExactly(new BigDecimal("345.00"), new BigDecimal("460.00"),
                new BigDecimal("575.00"));
        assertThat(totals(descending)).usingElementComparator(BigDecimal::compareTo).containsExactly(new BigDecimal("1610.00"), new BigDecimal("1495.00"),
                new BigDecimal("1380.00"));
    }

    @Test
    @DisplayName("Loads only the rows of the page from the database, not every sale")
    void loadsOnlyThePage() {
        Statistics statistics = store.getBean(EntityManagerFactory.class).unwrap(SessionFactory.class)
                .getStatistics();
        statistics.clear();

        Reply page = list("/api/v1/sales?" + OURS + "&size=2&page=1");

        long loaded = statistics.getEntityStatistics(Sale.class.getName()).getLoadCount();
        assertThat(page.<Number>read("$.totalElements").longValue()).isEqualTo(SALES);
        assertThat(loaded).isLessThanOrEqualTo(2);
    }

    private static List<BigDecimal> totals(Reply page) {
        return page.<List<Number>>read("$.content[*].total").stream()
                .map(value -> new BigDecimal(value.toString()))
                .toList();
    }

    /** A page of the store's sales list, as the orders screen asks for it. */
    private static Reply list(String query) {
        return storeApi.get(query, storeToken).ok();
    }
}
