package com.medinasystems.pos.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-20 (equipment attribute validation) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class CategoryAttributeTest {

    private static final Category PHONES = new Category("Phones", null, true);

    @Test
    @DisplayName("Keeps the definition of a text characteristic")
    void keepsTextDefinition() {
        CategoryAttribute attribute = new CategoryAttribute(PHONES, "model", "Model", AttributeDataType.TEXT, null,
                true, 2, true);

        assertThat(attribute.getCategory()).isSameAs(PHONES);
        assertThat(attribute.getCode()).isEqualTo("model");
        assertThat(attribute.getName()).isEqualTo("Model");
        assertThat(attribute.getDataType()).isEqualTo(AttributeDataType.TEXT);
        assertThat(attribute.getOptions()).isNull();
        assertThat(attribute.isRequired()).isTrue();
        assertThat(attribute.getSortOrder()).isEqualTo(2);
        assertThat(attribute.isActive()).isTrue();
    }

    @ParameterizedTest(name = "options are ignored for {0}")
    @EnumSource(value = AttributeDataType.class, names = {"TEXT", "NUMBER", "DATE"})
    @DisplayName("Drops the options of a characteristic that is not a list")
    void ignoresOptionsForNonList(AttributeDataType type) {
        CategoryAttribute attribute = new CategoryAttribute(PHONES, "code", "Name", type, List.of("A", "B"), false,
                1, true);

        assertThat(attribute.getOptions()).isNull();
    }

    @Test
    @DisplayName("Keeps the options of a list trimmed, without blanks or duplicates, in their order")
    void keepsTrimmedDistinctOptions() {
        CategoryAttribute attribute = new CategoryAttribute(PHONES, "color", "Color", AttributeDataType.LIST,
                Arrays.asList(" Black ", "White", "Black", " ", null, "Silver"), true, 1, true);

        assertThat(attribute.getOptions()).containsExactly("Black", "White", "Silver");
    }

    @Test
    @DisplayName("Rejects a list characteristic without options")
    void rejectsListWithoutOptions() {
        assertThatThrownBy(() -> new CategoryAttribute(PHONES, "color", "Color", AttributeDataType.LIST, null, true,
                1, true))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ATTRIBUTE_OPTIONS_REQUIRED"));
    }

    @Test
    @DisplayName("Rejects a list characteristic with an empty list of options")
    void rejectsListWithEmptyOptions() {
        assertThatThrownBy(() -> new CategoryAttribute(PHONES, "color", "Color", AttributeDataType.LIST, List.of(),
                true, 1, true))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ATTRIBUTE_OPTIONS_REQUIRED"));
    }

    @Test
    @DisplayName("Rejects a list characteristic whose options are all blank or null")
    void rejectsListWithOnlyBlankOptions() {
        assertThatThrownBy(() -> new CategoryAttribute(PHONES, "color", "Color", AttributeDataType.LIST,
                Arrays.asList(" ", "", null), true, 1, true))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ATTRIBUTE_OPTIONS_REQUIRED"));
    }

    @Test
    @DisplayName("Creates an inactive characteristic when asked to")
    void createsInactive() {
        CategoryAttribute attribute = new CategoryAttribute(PHONES, "notes", "Notes", AttributeDataType.TEXT, null,
                false, 1, false);

        assertThat(attribute.isActive()).isFalse();
    }

    @Test
    @DisplayName("Rejects a characteristic without a category")
    void rejectsNullCategory() {
        assertThatNullPointerException()
                .isThrownBy(() -> new CategoryAttribute(null, "model", "Model", AttributeDataType.TEXT, null, true, 1,
                        true))
                .withMessage("category is required");
    }

    @Test
    @DisplayName("Rejects a characteristic without a code")
    void rejectsNullCode() {
        assertThatNullPointerException()
                .isThrownBy(() -> new CategoryAttribute(PHONES, null, "Model", AttributeDataType.TEXT, null, true, 1,
                        true))
                .withMessage("code is required");
    }

    @Test
    @DisplayName("Rejects a characteristic without a name")
    void rejectsNullName() {
        assertThatNullPointerException()
                .isThrownBy(() -> new CategoryAttribute(PHONES, "model", null, AttributeDataType.TEXT, null, true, 1,
                        true))
                .withMessage("name is required");
    }

    @Test
    @DisplayName("Rejects a characteristic without a data type")
    void rejectsNullDataType() {
        assertThatNullPointerException()
                .isThrownBy(() -> new CategoryAttribute(PHONES, "model", "Model", null, null, true, 1, true))
                .withMessage("dataType is required");
    }

    @Test
    @DisplayName("Updates the name, options, required flag, order and active flag when code and type match")
    void updatesMutableFields() {
        CategoryAttribute attribute = new CategoryAttribute(PHONES, "color", "Color", AttributeDataType.LIST,
                List.of("Black"), true, 1, true);

        attribute.update("color", AttributeDataType.LIST, "Colour", List.of("Black", "Grey"), false, 5, false);

        assertThat(attribute.getName()).isEqualTo("Colour");
        assertThat(attribute.getOptions()).containsExactly("Black", "Grey");
        assertThat(attribute.isRequired()).isFalse();
        assertThat(attribute.getSortOrder()).isEqualTo(5);
        assertThat(attribute.isActive()).isFalse();
    }

    @Test
    @DisplayName("Reactivates an inactive characteristic through an update")
    void reactivates() {
        CategoryAttribute attribute = new CategoryAttribute(PHONES, "notes", "Notes", AttributeDataType.TEXT, null,
                false, 1, false);

        attribute.update("notes", AttributeDataType.TEXT, "Notes", null, false, 1, true);

        assertThat(attribute.isActive()).isTrue();
    }

    @Test
    @DisplayName("Rejects an update that changes the code")
    void rejectsChangedCode() {
        CategoryAttribute attribute = new CategoryAttribute(PHONES, "color", "Color", AttributeDataType.TEXT, null,
                true, 1, true);

        assertThatThrownBy(() -> attribute.update("colour", AttributeDataType.TEXT, "Color", null, true, 1, true))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ATTRIBUTE_CODE_IMMUTABLE"));
    }

    @Test
    @DisplayName("Rejects an update without a code")
    void rejectsNullCodeOnUpdate() {
        CategoryAttribute attribute = new CategoryAttribute(PHONES, "color", "Color", AttributeDataType.TEXT, null,
                true, 1, true);

        assertThatThrownBy(() -> attribute.update(null, AttributeDataType.TEXT, "Color", null, true, 1, true))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ATTRIBUTE_CODE_IMMUTABLE"));
    }

    @Test
    @DisplayName("Rejects an update that changes the data type")
    void rejectsChangedType() {
        CategoryAttribute attribute = new CategoryAttribute(PHONES, "capacity", "Capacity", AttributeDataType.TEXT,
                null, true, 1, true);

        assertThatThrownBy(() -> attribute.update("capacity", AttributeDataType.NUMBER, "Capacity", null, true, 1,
                true))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ATTRIBUTE_TYPE_IMMUTABLE"));
    }

    @Test
    @DisplayName("Rejects an update without a data type")
    void rejectsNullTypeOnUpdate() {
        CategoryAttribute attribute = new CategoryAttribute(PHONES, "capacity", "Capacity", AttributeDataType.TEXT,
                null, true, 1, true);

        assertThatThrownBy(() -> attribute.update("capacity", null, "Capacity", null, true, 1, true))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ATTRIBUTE_TYPE_IMMUTABLE"));
    }

    @Test
    @DisplayName("Reports a changed code before a changed data type")
    void checksCodeBeforeType() {
        CategoryAttribute attribute = new CategoryAttribute(PHONES, "capacity", "Capacity", AttributeDataType.TEXT,
                null, true, 1, true);

        assertThatThrownBy(() -> attribute.update("other", AttributeDataType.NUMBER, "Capacity", null, true, 1, true))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ATTRIBUTE_CODE_IMMUTABLE"));
    }

    @Test
    @DisplayName("Rejects an update without a name")
    void requiresNameOnUpdate() {
        CategoryAttribute attribute = new CategoryAttribute(PHONES, "capacity", "Capacity", AttributeDataType.TEXT,
                null, true, 1, true);

        assertThatNullPointerException()
                .isThrownBy(() -> attribute.update("capacity", AttributeDataType.TEXT, null, null, true, 1, true))
                .withMessage("name is required");
    }

    @Test
    @DisplayName("Rejects an update of a list characteristic that leaves it without options")
    void requiresOptionsForListOnUpdate() {
        CategoryAttribute attribute = new CategoryAttribute(PHONES, "color", "Color", AttributeDataType.LIST,
                List.of("Black"), true, 1, true);

        assertThatThrownBy(() -> attribute.update("color", AttributeDataType.LIST, "Color", List.of(" "), true, 1,
                true))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ATTRIBUTE_OPTIONS_REQUIRED"));
    }

    @Test
    @DisplayName("Ignores the options sent with an update of a text characteristic")
    void ignoresOptionsWhenUpdatingText() {
        CategoryAttribute attribute = new CategoryAttribute(PHONES, "model", "Model", AttributeDataType.TEXT, null,
                true, 1, true);

        attribute.update("model", AttributeDataType.TEXT, "Model", List.of("A"), true, 1, true);

        assertThat(attribute.getOptions()).isNull();
    }
}
