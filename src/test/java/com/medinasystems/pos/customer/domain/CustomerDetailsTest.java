package com.medinasystems.pos.customer.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.function.Function;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-18 (customer rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class CustomerDetailsTest {

    private static final String VALID_RTN = "0801199012345";

    private static CustomerDetails person(String firstName, String middleName, String lastName,
            String secondLastName, DocumentType documentType, String documentNumber) {
        return new CustomerDetails(null, CustomerType.PERSON, documentType, documentNumber, firstName, middleName,
                lastName, secondLastName, null, null, null, null, null, true);
    }

    private static CustomerDetails company(String businessName, DocumentType documentType, String documentNumber) {
        return new CustomerDetails(null, CustomerType.COMPANY, documentType, documentNumber, null, null, null, null,
                businessName, null, null, null, null, true);
    }

    private static Arguments field(String name, int maxLength, Function<String, CustomerDetails> build) {
        return Arguments.of(name, maxLength, build);
    }

    static Stream<Arguments> fieldLimits() {
        return Stream.of(
                field("externalCode", 50, v -> new CustomerDetails(v, CustomerType.PERSON, DocumentType.NONE, null,
                        "Ana", null, "Perez", null, null, null, null, null, null, true)),
                field("documentNumber", 20, v -> person("Ana", null, "Perez", null, DocumentType.RTN, v)),
                field("firstName", 60, v -> person(v, null, "Perez", null, DocumentType.NONE, null)),
                field("middleName", 60, v -> person("Ana", v, "Perez", null, DocumentType.NONE, null)),
                field("lastName", 60, v -> person("Ana", null, v, null, DocumentType.NONE, null)),
                field("secondLastName", 60, v -> person("Ana", null, "Perez", v, DocumentType.NONE, null)),
                field("businessName", 200, v -> company(v, DocumentType.NONE, null)),
                field("phone", 20, v -> new CustomerDetails(null, CustomerType.PERSON, DocumentType.NONE, null,
                        "Ana", null, "Perez", null, null, v, null, null, null, true)),
                field("email", 150, v -> new CustomerDetails(null, CustomerType.PERSON, DocumentType.NONE, null,
                        "Ana", null, "Perez", null, null, null, v, null, null, true)),
                field("address", 300, v -> new CustomerDetails(null, CustomerType.PERSON, DocumentType.NONE, null,
                        "Ana", null, "Perez", null, null, null, null, v, null, true)));
    }

    @Test
    @DisplayName("Accepts a person with a first and a last name and clears the business name")
    void personWithFirstAndLastNameIsAccepted() {
        CustomerDetails details = new CustomerDetails(null, CustomerType.PERSON, DocumentType.NONE, null,
                "Ana", null, "Perez", null, "Acme", null, null, null, null, true);

        assertThat(details.customerType()).isEqualTo(CustomerType.PERSON);
        assertThat(details.firstName()).isEqualTo("Ana");
        assertThat(details.lastName()).isEqualTo("Perez");
        assertThat(details.businessName()).isNull();
    }

    @ParameterizedTest(name = "first name [{0}] is rejected for a person")
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("Rejects a person without a first name")
    void personWithoutFirstNameIsRejected(String firstName) {
        assertThatThrownBy(() -> person(firstName, null, "Perez", null, DocumentType.NONE, null))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CUSTOMER_NAME_REQUIRED"));
    }

    @ParameterizedTest(name = "last name [{0}] is rejected for a person")
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("Rejects a person without a last name")
    void personWithoutLastNameIsRejected(String lastName) {
        assertThatThrownBy(() -> person("Ana", null, lastName, null, DocumentType.NONE, null))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CUSTOMER_NAME_REQUIRED"));
    }

    @Test
    @DisplayName("Keeps the middle and second last name of a person when they are given")
    void personKeepsOptionalNames() {
        CustomerDetails details = person("Ana", "Maria", "Perez", "Lopez", DocumentType.NONE, null);

        assertThat(details.middleName()).isEqualTo("Maria");
        assertThat(details.secondLastName()).isEqualTo("Lopez");
    }

    @Test
    @DisplayName("Turns blank middle and second last names of a person into null")
    void personBlankOptionalNamesBecomeNull() {
        CustomerDetails details = person("Ana", "   ", "Perez", "", DocumentType.NONE, null);

        assertThat(details.middleName()).isNull();
        assertThat(details.secondLastName()).isNull();
    }

    @Test
    @DisplayName("Trims the names of a person")
    void personNamesAreTrimmed() {
        CustomerDetails details = person("  Ana  ", null, " Perez ", null, DocumentType.NONE, null);

        assertThat(details.firstName()).isEqualTo("Ana");
        assertThat(details.lastName()).isEqualTo("Perez");
    }

    @Test
    @DisplayName("Accepts a company with a business name and clears the names of a person")
    void companyWithBusinessNameClearsPersonNames() {
        CustomerDetails details = new CustomerDetails(null, CustomerType.COMPANY, DocumentType.RTN, VALID_RTN,
                "Juan", "Carlos", "Lopez", "Mejia", "Acme", null, null, null, null, true);

        assertThat(details.businessName()).isEqualTo("Acme");
        assertThat(details.firstName()).isNull();
        assertThat(details.middleName()).isNull();
        assertThat(details.lastName()).isNull();
        assertThat(details.secondLastName()).isNull();
    }

    @ParameterizedTest(name = "business name [{0}] is rejected for a company")
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("Rejects a company without a business name")
    void companyWithoutBusinessNameIsRejected(String businessName) {
        assertThatThrownBy(() -> company(businessName, DocumentType.NONE, null))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CUSTOMER_BUSINESS_NAME_REQUIRED"));
    }

    @Test
    @DisplayName("Trims the business name of a company")
    void businessNameIsTrimmed() {
        CustomerDetails details = company("  Acme  ", DocumentType.NONE, null);

        assertThat(details.businessName()).isEqualTo("Acme");
    }

    @ParameterizedTest(name = "document type {0} accepts a document number")
    @EnumSource(value = DocumentType.class, names = {"RTN", "DNI", "PASSPORT"})
    @DisplayName("Accepts a document number for RTN, DNI and PASSPORT")
    void documentTypesWithNumberAreAccepted(DocumentType documentType) {
        CustomerDetails details = person("Ana", null, "Perez", null, documentType, VALID_RTN);

        assertThat(details.documentType()).isEqualTo(documentType);
        assertThat(details.documentNumber()).isEqualTo(VALID_RTN);
    }

    @ParameterizedTest(name = "document type {0} requires a document number")
    @EnumSource(value = DocumentType.class, names = {"RTN", "DNI", "PASSPORT"})
    @DisplayName("Rejects a missing document number for RTN, DNI and PASSPORT")
    void documentTypesWithoutNumberAreRejected(DocumentType documentType) {
        assertThatThrownBy(() -> person("Ana", null, "Perez", null, documentType, null))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CUSTOMER_DOCUMENT_NUMBER_REQUIRED"));
    }

    @ParameterizedTest(name = "blank document number [{0}] is rejected for RTN")
    @ValueSource(strings = {"", "   "})
    @DisplayName("Rejects a blank document number for RTN")
    void blankDocumentNumberIsRejected(String documentNumber) {
        assertThatThrownBy(() -> person("Ana", null, "Perez", null, DocumentType.RTN, documentNumber))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CUSTOMER_DOCUMENT_NUMBER_REQUIRED"));
    }

    @Test
    @DisplayName("Clears the document number when the document type is NONE")
    void noneDocumentTypeClearsNumber() {
        CustomerDetails details = person("Ana", null, "Perez", null, DocumentType.NONE, VALID_RTN);

        assertThat(details.documentType()).isEqualTo(DocumentType.NONE);
        assertThat(details.documentNumber()).isNull();
    }

    @Test
    @DisplayName("Accepts a company with the final consumer document type and no document number")
    void companyWithNoneDocumentIsAccepted() {
        CustomerDetails details = company("Acme", DocumentType.NONE, null);

        assertThat(details.documentType()).isEqualTo(DocumentType.NONE);
        assertThat(details.documentNumber()).isNull();
    }

    @Test
    @DisplayName("Trims the document number")
    void documentNumberIsTrimmed() {
        CustomerDetails details = person("Ana", null, "Perez", null, DocumentType.RTN, "  " + VALID_RTN + " ");

        assertThat(details.documentNumber()).isEqualTo(VALID_RTN);
    }

    @Test
    @DisplayName("Turns blank optional text into null")
    void blankOptionalTextBecomesNull() {
        CustomerDetails details = new CustomerDetails("  ", CustomerType.PERSON, DocumentType.NONE, null, "Ana",
                null, "Perez", null, null, "", " ", "   ", null, true);

        assertThat(details.externalCode()).isNull();
        assertThat(details.phone()).isNull();
        assertThat(details.email()).isNull();
        assertThat(details.address()).isNull();
    }

    @Test
    @DisplayName("Trims the contact data and the external code")
    void contactDataIsTrimmed() {
        CustomerDetails details = new CustomerDetails(" C-001 ", CustomerType.PERSON, DocumentType.NONE, null, "Ana",
                null, "Perez", null, null, " 9999-0000 ", " ana@example.hn ", " Col. Centro ", null, true);

        assertThat(details.externalCode()).isEqualTo("C-001");
        assertThat(details.phone()).isEqualTo("9999-0000");
        assertThat(details.email()).isEqualTo("ana@example.hn");
        assertThat(details.address()).isEqualTo("Col. Centro");
    }

    @Test
    @DisplayName("Keeps the price list and the active flag as given")
    void priceListAndActiveFlagPassThrough() {
        CustomerDetails details = new CustomerDetails(null, CustomerType.PERSON, DocumentType.NONE, null, "Ana",
                null, "Perez", null, null, null, null, null, 7L, false);

        assertThat(details.priceListId()).isEqualTo(7L);
        assertThat(details.active()).isFalse();
    }

    @ParameterizedTest(name = "{0} accepts {1} characters")
    @MethodSource("fieldLimits")
    @DisplayName("Accepts a field at its maximum length")
    void fieldAtMaximumLengthIsAccepted(String field, int maxLength, Function<String, CustomerDetails> build) {
        CustomerDetails details = build.apply("A".repeat(maxLength));

        assertThat(details).isNotNull();
    }

    @ParameterizedTest(name = "{0} rejects {1} plus one characters")
    @MethodSource("fieldLimits")
    @DisplayName("Rejects a field one character longer than its maximum length")
    void fieldOverMaximumLengthIsRejected(String field, int maxLength, Function<String, CustomerDetails> build) {
        assertThatThrownBy(() -> build.apply("A".repeat(maxLength + 1)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CUSTOMER_FIELD_TOO_LONG"));
    }

    @Test
    @DisplayName("Checks the length after trimming the value")
    void lengthIsCheckedAfterTrimming() {
        String padded = "  " + "A".repeat(60) + "  ";

        CustomerDetails details = person(padded, null, "Perez", null, DocumentType.NONE, null);

        assertThat(details.firstName()).isEqualTo("A".repeat(60));
    }

    @Test
    @DisplayName("Rejects a null customer type")
    void nullCustomerTypeIsRejected() {
        assertThatNullPointerException()
                .isThrownBy(() -> new CustomerDetails(null, null, DocumentType.NONE, null, "Ana", null, "Perez",
                        null, null, null, null, null, null, true))
                .withMessage("customerType is required");
    }

    @Test
    @DisplayName("Rejects a null document type")
    void nullDocumentTypeIsRejected() {
        assertThatNullPointerException()
                .isThrownBy(() -> new CustomerDetails(null, CustomerType.PERSON, null, null, "Ana", null, "Perez",
                        null, null, null, null, null, null, true))
                .withMessage("documentType is required");
    }
}
