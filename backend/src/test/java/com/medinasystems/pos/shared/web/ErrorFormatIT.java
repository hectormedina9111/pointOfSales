package com.medinasystems.pos.shared.web;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.http.HttpHeaders.ACCEPT_LANGUAGE;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.medinasystems.pos.TestcontainersConfiguration;
import com.medinasystems.pos.organization.application.CountryService;
import com.medinasystems.pos.support.MockMvcSessions;
import com.medinasystems.pos.support.TestData;
import com.medinasystems.pos.support.TestUsers;

/**
 * Covers IT-10 (error format) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": errors are RFC 9457
 * problem details with a {@code code}, in Spanish by default or in English when the request asks for it, and a validation
 * error lists every invalid field.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("central")
class ErrorFormatIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext context;

    @Autowired
    private CountryService countries;

    private String token;

    @BeforeEach
    void signInAsAdministrator() throws Exception {
        token = MockMvcSessions.accessToken(mockMvc, TestUsers.of(context).admin());
    }

    @Test
    @DisplayName("A validation error is a 400 problem that lists every invalid field, in Spanish by default")
    void validationErrorListsTheInvalidFields() throws Exception {
        mockMvc.perform(authorized(post("/api/v1/branches")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.detail").value("La solicitud contiene datos no válidos"))
                .andExpect(jsonPath("$.errors[*].field").value(containsInAnyOrder(
                        "code", "name", "countryId", "allowNegativeStock", "active")))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
    }

    @Test
    @DisplayName("The same validation error comes in English with Accept-Language: en")
    void validationErrorInEnglish() throws Exception {
        mockMvc.perform(authorized(post("/api/v1/branches")).header(ACCEPT_LANGUAGE, "en")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Only a name\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The request contains invalid data"))
                .andExpect(jsonPath("$.errors[*].field").value(hasItems("code", "countryId")));
    }

    @Test
    @DisplayName("A missing resource is a 404 problem with its code, translated by Accept-Language")
    void notFoundIsTranslated() throws Exception {
        mockMvc.perform(authorized(get("/api/v1/branches/{id}", 987654321L)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.title").value("Recurso no encontrado"));
        mockMvc.perform(authorized(get("/api/v1/branches/{id}", 987654321L)).header(ACCEPT_LANGUAGE, "en"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Resource not found"));
    }

    @Test
    @DisplayName("A broken business rule is a 422 problem with its own code and translated texts")
    void businessRuleIsTranslated() throws Exception {
        String code = TestData.uniqueCode("E");
        String branch = branchJson(code);
        mockMvc.perform(authorized(post("/api/v1/branches")).contentType(MediaType.APPLICATION_JSON).content(branch))
                .andExpect(status().is2xxSuccessful());

        mockMvc.perform(authorized(post("/api/v1/branches")).contentType(MediaType.APPLICATION_JSON).content(branch))
                .andExpect(status().is(422))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("DUPLICATE_BRANCH_CODE"))
                .andExpect(jsonPath("$.title").value("Regla de negocio incumplida"))
                .andExpect(jsonPath("$.detail").value("El código de la sucursal ya está en uso"));
        mockMvc.perform(authorized(post("/api/v1/branches")).header(ACCEPT_LANGUAGE, "en")
                        .contentType(MediaType.APPLICATION_JSON).content(branch))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.title").value("Business rule violated"))
                .andExpect(jsonPath("$.detail").value("The branch code is already in use"));
    }

    @Test
    @DisplayName("An unreadable body is a 400 problem too, not an HTML page or a stack trace")
    void unreadableBodyIsAProblem() throws Exception {
        mockMvc.perform(authorized(post("/api/v1/branches")).contentType(MediaType.APPLICATION_JSON).content("{oops"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400));
    }

    private String branchJson(String code) {
        long country = countries.list(org.springframework.data.domain.Pageable.unpaged()).getContent().stream()
                .filter(view -> TestData.COUNTRY.equals(view.isoCode())).findFirst().orElseThrow().id();
        return """
                {"code":"%s","name":"Errors branch","countryId":%d,"allowNegativeStock":false,"active":true}"""
                .formatted(code, country);
    }

    private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder request) {
        return MockMvcSessions.as(token, request);
    }
}
