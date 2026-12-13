package com.medinasystems.pos.catalog.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import com.medinasystems.pos.catalog.domain.Category;
import com.medinasystems.pos.catalog.infrastructure.CategoryRepository;
import com.medinasystems.pos.catalog.infrastructure.ProductRepository;
import com.medinasystems.pos.shared.AuditEvent;
import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-11 (categories) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    @Mock
    private CategoryRepository categories;
    @Mock
    private ProductRepository products;
    @Mock
    private ApplicationEventPublisher events;

    private CategoryService service;

    @Test
    @DisplayName("Rejects moving a category under its grandchild and publishes no audit event")
    void rejectsMoveUnderGrandchild() {
        service = new CategoryService(categories, products, events);
        Category food = category(1L, "Food", null);
        Category drinks = category(2L, "Drinks", food);
        Category soda = category(3L, "Soda", drinks);
        when(categories.findById(1L)).thenReturn(Optional.of(food));
        when(categories.findById(3L)).thenReturn(Optional.of(soda));

        assertThatThrownBy(() -> service.update(1L, new CategoryData("Food", 3L, true)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CATEGORY_CYCLE"));
        verifyNoInteractions(events);
    }

    @Test
    @DisplayName("Rejects a category that is its own parent and publishes no audit event")
    void rejectsSelfParent() {
        service = new CategoryService(categories, products, events);
        Category food = category(1L, "Food", null);
        when(categories.findById(1L)).thenReturn(Optional.of(food));

        assertThatThrownBy(() -> service.update(1L, new CategoryData("Food", 1L, true)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CATEGORY_CYCLE"));
        verifyNoInteractions(events);
    }

    @Test
    @DisplayName("Moves a category under a parent from an unrelated branch and audits the new parent")
    void movesUnderUnrelatedBranch() {
        service = new CategoryService(categories, products, events);
        Category food = category(1L, "Food", null);
        Category bakery = category(2L, "Bakery", food);
        Category electronics = category(3L, "Electronics", null);
        Category phones = category(4L, "Phones", electronics);
        when(categories.findById(2L)).thenReturn(Optional.of(bakery));
        when(categories.findById(4L)).thenReturn(Optional.of(phones));

        CategoryView view = service.update(2L, new CategoryData("Bakery", 4L, true));

        assertThat(view.parentId()).isEqualTo(4L);
        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(events).publishEvent(captor.capture());
        assertThat(captor.getValue().action()).isEqualTo("CATEGORY_UPDATED");
        assertThat(captor.getValue().newValues()).containsEntry("parentId", 4L);
    }

    private static Category category(long id, String name, Category parent) {
        Category category = new Category(name, parent, true);
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }
}
