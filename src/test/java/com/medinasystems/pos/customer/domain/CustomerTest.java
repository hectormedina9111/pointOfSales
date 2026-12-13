package com.medinasystems.pos.customer.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-18 (customer rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class CustomerTest {

    private static final String VALID_RTN = "0801199012345";

    private static CustomerDetails person(String firstName, String middleName, String lastName,
            String secondLastName) {
        return new CustomerDetails(null, CustomerType.PERSON, DocumentType.NONE, null, firstName, middleName,
                lastName, secondLastName, null, null, null, null, null, true);
    }

    private static CustomerDetails company(String businessName) {
        return new CustomerDetails(null, CustomerType.COMPANY, DocumentType.NONE, null, null, null, null, null,
                businessName, null, null, null, null, true);
    }

    @Test
    @DisplayName("Copies every field of the details when a customer is created")
    void constructorCopiesEveryField() {
        CustomerDetails details = new CustomerDetails("C-001", CustomerType.PERSON, DocumentType.RTN, VALID_RTN,
                "Ana", "Maria", "Perez", "Lopez", null, "9999-0000", "ana@example.hn", "Col. Centro", 3L, true);

        Customer customer = new Customer(details);

        assertThat(customer.getExternalCode()).isEqualTo("C-001");
        assertThat(customer.getCustomerType()).isEqualTo(CustomerType.PERSON);
        assertThat(customer.getDocumentType()).isEqualTo(DocumentType.RTN);
        assertThat(customer.getDocumentNumber()).isEqualTo(VALID_RTN);
        assertThat(customer.getFirstName()).isEqualTo("Ana");
        assertThat(customer.getMiddleName()).isEqualTo("Maria");
        assertThat(customer.getLastName()).isEqualTo("Perez");
        assertThat(customer.getSecondLastName()).isEqualTo("Lopez");
        assertThat(customer.getBusinessName()).isNull();
        assertThat(customer.getPhone()).isEqualTo("9999-0000");
        assertThat(customer.getEmail()).isEqualTo("ana@example.hn");
        assertThat(customer.getAddress()).isEqualTo("Col. Centro");
        assertThat(customer.getPriceListId()).isEqualTo(3L);
        assertThat(customer.isActive()).isTrue();
    }

    @Test
    @DisplayName("A customer created inactive is inactive")
    void constructorKeepsInactiveFlag() {
        CustomerDetails details = new CustomerDetails(null, CustomerType.COMPANY, DocumentType.NONE, null, null,
                null, null, null, "Acme", null, null, null, null, false);

        assertThat(new Customer(details).isActive()).isFalse();
    }

    @Test
    @DisplayName("Shows the first, middle, last and second last name of a person in order")
    void personDisplayNameHasAllNames() {
        Customer customer = new Customer(person("Ana", "Maria", "Perez", "Lopez"));

        assertThat(customer.getDisplayName()).isEqualTo("Ana Maria Perez Lopez");
    }

    @Test
    @DisplayName("Shows only the names present for a person without middle name")
    void personDisplayNameWithoutMiddleName() {
        Customer customer = new Customer(person("Ana", null, "Perez", null));

        assertThat(customer.getDisplayName()).isEqualTo("Ana Perez");
    }

    @Test
    @DisplayName("Shows the first and last name of a person without second last name")
    void personDisplayNameWithoutSecondLastName() {
        Customer customer = new Customer(person("Ana", "Maria", "Perez", null));

        assertThat(customer.getDisplayName()).isEqualTo("Ana Maria Perez");
    }

    @Test
    @DisplayName("Shows the business name as the display name of a company")
    void companyDisplayNameIsBusinessName() {
        Customer customer = new Customer(company("Acme"));

        assertThat(customer.getDisplayName()).isEqualTo("Acme");
    }

    @Test
    @DisplayName("Replaces every editable field when a customer is updated")
    void updateReplacesEveryField() {
        Customer customer = new Customer(person("Ana", null, "Perez", null));
        CustomerDetails details = new CustomerDetails("C-002", CustomerType.COMPANY, DocumentType.RTN, VALID_RTN,
                "Juan", "Carlos", "Lopez", "Mejia", "Acme", "2222-3333", "info@acme.hn", "Barrio Abajo", 5L, false);

        customer.update(details);

        assertThat(customer.getExternalCode()).isEqualTo("C-002");
        assertThat(customer.getCustomerType()).isEqualTo(CustomerType.COMPANY);
        assertThat(customer.getDocumentType()).isEqualTo(DocumentType.RTN);
        assertThat(customer.getDocumentNumber()).isEqualTo(VALID_RTN);
        assertThat(customer.getFirstName()).isNull();
        assertThat(customer.getLastName()).isNull();
        assertThat(customer.getBusinessName()).isEqualTo("Acme");
        assertThat(customer.getPhone()).isEqualTo("2222-3333");
        assertThat(customer.getEmail()).isEqualTo("info@acme.hn");
        assertThat(customer.getAddress()).isEqualTo("Barrio Abajo");
        assertThat(customer.getPriceListId()).isEqualTo(5L);
        assertThat(customer.isActive()).isFalse();
        assertThat(customer.getDisplayName()).isEqualTo("Acme");
    }

    @Test
    @DisplayName("Recalculates the display name when a person is updated")
    void updateRecalculatesDisplayName() {
        Customer customer = new Customer(person("Ana", null, "Perez", null));

        customer.update(person("Ana", null, "Gomez", null));

        assertThat(customer.getDisplayName()).isEqualTo("Ana Gomez");
    }

    @Test
    @DisplayName("Deactivates a customer and keeps its data")
    void deactivateKeepsData() {
        Customer customer = new Customer(new CustomerDetails(null, CustomerType.PERSON, DocumentType.RTN,
                VALID_RTN, "Ana", null, "Perez", null, null, null, null, null, null, true));

        customer.deactivate();

        assertThat(customer.isActive()).isFalse();
        assertThat(customer.getDocumentNumber()).isEqualTo(VALID_RTN);
        assertThat(customer.getDisplayName()).isEqualTo("Ana Perez");
    }
}
