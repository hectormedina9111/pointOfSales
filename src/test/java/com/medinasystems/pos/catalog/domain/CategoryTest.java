package com.medinasystems.pos.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-11 (categories) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class CategoryTest {

    private static final String FOOD = "Food";

    @Test
    @DisplayName("Rejects a category that is its own parent")
    void rejectsCategoryAsItsOwnParent() {
        Category food = category(FOOD, null, 1L);

        assertThatThrownBy(() -> food.update(FOOD, food, true, false))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CATEGORY_CYCLE"));
        assertThat(food.getParent()).isNull();
    }

    @Test
    @DisplayName("Rejects moving a category under its own child")
    void rejectsMovingUnderChild() {
        Category food = category(FOOD, null, 1L);
        Category drinks = category("Drinks", food, 2L);

        assertThatThrownBy(() -> food.update(FOOD, drinks, true, false))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CATEGORY_CYCLE"));
        assertThat(food.getParent()).isNull();
    }

    @Test
    @DisplayName("Rejects moving a category under its own grandchild and keeps its name and parent")
    void rejectsMovingUnderGrandchildAndKeepsState() {
        Category food = category(FOOD, null, 1L);
        Category drinks = category("Drinks", food, 2L);
        Category soda = category("Soda", drinks, 3L);

        assertThatThrownBy(() -> food.update("Renamed", soda, true, false))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CATEGORY_CYCLE"));
        assertThat(food.getName()).isEqualTo(FOOD);
        assertThat(food.getParent()).isNull();
    }

    @Test
    @DisplayName("Detects a cycle when the ancestor is another instance with the same id")
    void detectsCycleThroughInstanceWithSameId() {
        Category food = category(FOOD, null, 1L);
        Category foodLoadedAgain = category("Food copy", null, 1L);
        Category drinks = category("Drinks", foodLoadedAgain, 2L);

        assertThatThrownBy(() -> food.update(FOOD, drinks, true, false))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CATEGORY_CYCLE"));
    }

    @Test
    @DisplayName("Accepts moving a category under a parent from an unrelated branch")
    void acceptsMoveUnderUnrelatedBranch() {
        Category food = category(FOOD, null, 1L);
        Category bakery = category("Bakery", food, 2L);
        Category electronics = category("Electronics", null, 3L);
        Category phones = category("Phones", electronics, 4L);

        bakery.update("Bakery", phones, true, false);

        assertThat(bakery.getParent()).isSameAs(phones);
    }

    @Test
    @DisplayName("Accepts a root category when the parent is removed")
    void acceptsRootCategory() {
        Category food = category(FOOD, null, 1L);
        Category bakery = category("Bakery", food, 2L);

        bakery.update("Bakery", null, true, false);

        assertThat(food.getParent()).isNull();
        assertThat(bakery.getParent()).isNull();
    }

    @Test
    @DisplayName("Rejects deactivating a category that still has active subcategories or products")
    void rejectsDeactivationWhileInUse() {
        Category food = category(FOOD, null, 1L);

        assertThatThrownBy(() -> food.update(FOOD, null, false, true))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CATEGORY_IN_USE"));
        assertThat(food.isActive()).isTrue();
    }

    @Test
    @DisplayName("Accepts deactivating a category that is not in use")
    void acceptsDeactivationWhenNotInUse() {
        Category food = category(FOOD, null, 1L);

        food.update(FOOD, null, false, false);

        assertThat(food.isActive()).isFalse();
    }

    @Test
    @DisplayName("Rejects a missing name")
    void rejectsMissingName() {
        Category food = category(FOOD, null, 1L);

        assertThatNullPointerException().isThrownBy(() -> food.update(null, null, true, false));
    }

    private static Category category(String name, Category parent, long id) {
        Category category = new Category(name, parent, true);
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }
}
