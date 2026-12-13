package com.medinasystems.pos.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.medinasystems.pos.catalog.AttributeDefinition;
import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-20 (equipment attribute validation) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class AttributeValuesTest {

    private static final AttributeDefinition MODEL =
            new AttributeDefinition("model", "Model", "TEXT", null, true);
    private static final AttributeDefinition NOTES =
            new AttributeDefinition("notes", "Notes", "TEXT", null, false);
    private static final AttributeDefinition CAPACITY =
            new AttributeDefinition("capacity", "Capacity", "NUMBER", null, false);
    private static final AttributeDefinition WARRANTY =
            new AttributeDefinition("warranty_until", "Warranty until", "DATE", null, false);
    private static final AttributeDefinition COLOR =
            new AttributeDefinition("color", "Color", "LIST", List.of("Black", "White"), true);

    @Test
    @DisplayName("Accepts no values when the template has no required characteristics")
    void acceptsNoValuesWhenNothingIsRequired() {
        Map<String, Object> result = AttributeValues.normalize(List.of(NOTES, CAPACITY), null);

        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("Rejects a characteristic that is not in the template")
    void rejectsUnknownCharacteristic() {
        assertThatThrownBy(() -> AttributeValues.normalize(List.of(MODEL), Map.of("model", "X", "serial", "Y")))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("UNKNOWN_ATTRIBUTE");
                    assertThat(e.getArguments()).containsExactly("serial");
                });
    }

    @Test
    @DisplayName("Reports an unknown characteristic before a missing required one")
    void checksUnknownBeforeRequired() {
        assertThatThrownBy(() -> AttributeValues.normalize(List.of(MODEL), Map.of("serial", "Y")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("UNKNOWN_ATTRIBUTE"));
    }

    @Test
    @DisplayName("Reports an unknown characteristic before the value of a known one is checked")
    void checksUnknownBeforeValueTypes() {
        assertThatThrownBy(() -> AttributeValues.normalize(List.of(CAPACITY),
                Map.of("capacity", "abc", "serial", "Y")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("UNKNOWN_ATTRIBUTE"));
    }

    @Test
    @DisplayName("Rejects equipment without a required characteristic")
    void rejectsMissingRequired() {
        assertThatThrownBy(() -> AttributeValues.normalize(List.of(MODEL), Map.of()))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("ATTRIBUTE_REQUIRED");
                    assertThat(e.getArguments()).containsExactly("Model");
                });
    }

    @Test
    @DisplayName("Treats a blank required text as missing")
    void rejectsBlankRequiredText() {
        assertThatThrownBy(() -> AttributeValues.normalize(List.of(MODEL), Map.of("model", "   ")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ATTRIBUTE_REQUIRED"));
    }

    @Test
    @DisplayName("Treats a null required value as missing")
    void rejectsNullRequired() {
        Map<String, Object> values = new HashMap<>();
        values.put("model", null);

        assertThatThrownBy(() -> AttributeValues.normalize(List.of(MODEL), values))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ATTRIBUTE_REQUIRED"));
    }

    @Test
    @DisplayName("Rejects a missing required characteristic when no values are given")
    void rejectsMissingRequiredWhenValuesAreNull() {
        assertThatThrownBy(() -> AttributeValues.normalize(List.of(MODEL), null))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ATTRIBUTE_REQUIRED"));
    }

    @Test
    @DisplayName("Reports the first missing required characteristic in template order")
    void reportsFirstMissingRequiredInTemplateOrder() {
        assertThatThrownBy(() -> AttributeValues.normalize(List.of(MODEL, COLOR), Map.of()))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("ATTRIBUTE_REQUIRED");
                    assertThat(e.getArguments()).containsExactly("Model");
                });
    }

    @Test
    @DisplayName("Omits optional characteristics whose values are blank")
    void omitsBlankOptionalValues() {
        Map<String, Object> result = AttributeValues.normalize(List.of(NOTES, CAPACITY),
                Map.of("notes", "  ", "capacity", ""));

        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("Trims text values")
    void trimsText() {
        Map<String, Object> result = AttributeValues.normalize(List.of(MODEL),
                Map.of("model", "  Latitude 5420  "));

        assertThat(result).containsExactly(entry("model", "Latitude 5420"));
    }

    @Test
    @DisplayName("Accepts a text as long as the maximum length once trimmed")
    void keepsTextAtMaxLength() {
        String longest = "a".repeat(AttributeValues.MAX_TEXT_LENGTH);

        Map<String, Object> result = AttributeValues.normalize(List.of(MODEL), Map.of("model", " " + longest + " "));

        assertThat(result).containsExactly(entry("model", longest));
    }

    @Test
    @DisplayName("Rejects a text longer than the maximum length")
    void rejectsTextTooLong() {
        String tooLong = "a".repeat(AttributeValues.MAX_TEXT_LENGTH + 1);

        assertThatThrownBy(() -> AttributeValues.normalize(List.of(MODEL), Map.of("model", tooLong)))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("INVALID_ATTRIBUTE_VALUE");
                    assertThat(e.getArguments()).containsExactly("Model");
                });
    }

    @Test
    @DisplayName("Stores a number given for a text characteristic as text")
    void convertsNumberToText() {
        Map<String, Object> result = AttributeValues.normalize(List.of(MODEL), Map.of("model", 42));

        assertThat(result).containsExactly(entry("model", "42"));
    }

    @Test
    @DisplayName("Rejects a boolean or a list given for a text characteristic")
    void rejectsBooleanAndListAsText() {
        assertThatThrownBy(() -> AttributeValues.normalize(List.of(MODEL), Map.of("model", Boolean.TRUE)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_ATTRIBUTE_VALUE"));
        assertThatThrownBy(() -> AttributeValues.normalize(List.of(MODEL), Map.of("model", List.of("x"))))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_ATTRIBUTE_VALUE"));
    }

    @Test
    @DisplayName("Keeps the decimals of a number as written")
    void keepsDecimalPrecision() {
        Map<String, Object> result = AttributeValues.normalize(List.of(CAPACITY), Map.of("capacity", "12.50"));

        assertThat(result).containsExactly(entry("capacity", new BigDecimal("12.50")));
    }

    @Test
    @DisplayName("Parses integer and decimal numbers given as Java numbers")
    void parsesIntegerAndDouble() {
        Map<String, Object> integer = AttributeValues.normalize(List.of(CAPACITY), Map.of("capacity", 16));
        Map<String, Object> decimal = AttributeValues.normalize(List.of(CAPACITY), Map.of("capacity", 0.5));

        assertThat(integer).containsExactly(entry("capacity", new BigDecimal("16")));
        assertThat(decimal).containsExactly(entry("capacity", new BigDecimal("0.5")));
    }

    @Test
    @DisplayName("Keeps zero as a value instead of treating it as missing")
    void keepsZero() {
        Map<String, Object> result = AttributeValues.normalize(List.of(CAPACITY), Map.of("capacity", 0));

        assertThat(result).containsExactly(entry("capacity", BigDecimal.ZERO));
    }

    @Test
    @DisplayName("Accepts scientific notation and surrounding spaces in a number")
    void acceptsScientificAndSpaces() {
        Map<String, Object> result = AttributeValues.normalize(List.of(CAPACITY), Map.of("capacity", "  1e3 "));

        assertThat(number(result, "capacity")).isEqualByComparingTo(new BigDecimal("1000"));
    }

    @ParameterizedTest(name = "number text \"{0}\" is rejected")
    @ValueSource(strings = {"abc", "12,50", "NaN"})
    @DisplayName("Rejects text that is not a number")
    void rejectsNonNumericText(String value) {
        assertThatThrownBy(() -> AttributeValues.normalize(List.of(CAPACITY), Map.of("capacity", value)))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("INVALID_ATTRIBUTE_VALUE");
                    assertThat(e.getArguments()).containsExactly("Capacity");
                });
    }

    @Test
    @DisplayName("Rejects a boolean given for a number characteristic")
    void rejectsBooleanAsNumber() {
        assertThatThrownBy(() -> AttributeValues.normalize(List.of(CAPACITY), Map.of("capacity", Boolean.TRUE)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_ATTRIBUTE_VALUE"));
    }

    @Test
    @DisplayName("Accepts ISO dates, including a leap day, and trims them")
    void acceptsIsoDates() {
        Map<String, Object> result = AttributeValues.normalize(List.of(WARRANTY),
                Map.of("warranty_until", "  2026-12-03 "));
        Map<String, Object> leapDay = AttributeValues.normalize(List.of(WARRANTY),
                Map.of("warranty_until", "2028-02-29"));

        assertThat(result).containsExactly(entry("warranty_until", "2026-12-03"));
        assertThat(leapDay).containsExactly(entry("warranty_until", "2028-02-29"));
    }

    @ParameterizedTest(name = "date \"{0}\" is rejected")
    @ValueSource(strings = {"2026-02-29", "2026-13-01", "2026-3-5", "03/12/2026", "2026-12-03T10:00:00Z", "20261203"})
    @DisplayName("Rejects dates that are not ISO yyyy-MM-dd or do not exist")
    void rejectsInvalidDates(String value) {
        assertThatThrownBy(() -> AttributeValues.normalize(List.of(WARRANTY), Map.of("warranty_until", value)))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("INVALID_ATTRIBUTE_VALUE");
                    assertThat(e.getArguments()).containsExactly("Warranty until");
                });
    }

    @Test
    @DisplayName("Accepts a list option ignoring surrounding spaces")
    void trimsListOption() {
        Map<String, Object> result = AttributeValues.normalize(List.of(COLOR), Map.of("color", " White "));

        assertThat(result).containsExactly(entry("color", "White"));
    }

    @ParameterizedTest(name = "list value \"{0}\" is rejected")
    @ValueSource(strings = {"Red", "black"})
    @DisplayName("Rejects a list value that is not one of the options, comparing case-sensitively")
    void rejectsOptionNotInList(String value) {
        assertThatThrownBy(() -> AttributeValues.normalize(List.of(COLOR), Map.of("color", value)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_ATTRIBUTE_VALUE"));
    }

    @Test
    @DisplayName("Rejects a non-text value for a list characteristic")
    void rejectsNonTextForList() {
        assertThatThrownBy(() -> AttributeValues.normalize(List.of(COLOR), Map.of("color", 1)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_ATTRIBUTE_VALUE"));
    }

    @Test
    @DisplayName("Rejects any value for a list characteristic whose template has no options")
    void rejectsListValueWithoutOptions() {
        AttributeDefinition size = new AttributeDefinition("size", "Size", "LIST", null, false);

        assertThatThrownBy(() -> AttributeValues.normalize(List.of(size), Map.of("size", "M")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_ATTRIBUTE_VALUE"));
    }

    @Test
    @DisplayName("Returns the normalized values in template order")
    void returnsValuesInTemplateOrder() {
        List<AttributeDefinition> template = List.of(MODEL, COLOR, CAPACITY, WARRANTY, NOTES);

        Map<String, Object> result = AttributeValues.normalize(template, Map.of(
                "notes", " Silver case ",
                "warranty_until", "2027-06-30",
                "capacity", "16",
                "color", " Black ",
                "model", "Latitude 5420"));

        assertThat(result).containsExactly(
                entry("model", "Latitude 5420"),
                entry("color", "Black"),
                entry("capacity", new BigDecimal("16")),
                entry("warranty_until", "2027-06-30"),
                entry("notes", "Silver case"));
    }

    private static BigDecimal number(Map<String, Object> result, String code) {
        return (BigDecimal) result.get(code);
    }
}
