package com.medinasystems.pos.organization.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.context.ApplicationContext;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.medinasystems.pos.TestcontainersConfiguration;
import com.medinasystems.pos.organization.application.CountryService;
import com.medinasystems.pos.organization.application.CountryView;
import com.medinasystems.pos.support.MockMvcSessions;
import com.medinasystems.pos.support.TestData;
import com.medinasystems.pos.support.TestUsers;

/**
 * Covers IT-14 (one country per central node) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": the
 * central node starts with its one country (Honduras, created at the first startup) and refuses a second one, while the
 * existing country can still be edited.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("central")
class SingleCountryIT {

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
    @DisplayName("Starts with exactly one country, Honduras")
    void startsWithOneCountry() throws Exception {
        mockMvc.perform(get("/api/v1/countries").header(AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].isoCode").value("HN"));
    }

    @Test
    @DisplayName("Refuses a second country with 422 SINGLE_COUNTRY_ONLY and creates nothing")
    void refusesASecondCountry() throws Exception {
        mockMvc.perform(post("/api/v1/countries").header(AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(countryJson("GT", "Guatemala", "GTQ", "America/Guatemala", "NIT", "NONE")))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("SINGLE_COUNTRY_ONLY"));

        assertThat(allCountries()).extracting(CountryView::isoCode).containsExactly(TestData.COUNTRY);
    }

    @Test
    @DisplayName("Refuses even the same country again: the rule is one country, whatever its code")
    void refusesTheSameCountryAgain() throws Exception {
        mockMvc.perform(post("/api/v1/countries").header(AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(countryJson("HN", "Honduras", "HNL", "America/Tegucigalpa", "RTN", "HN_SAR")))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("SINGLE_COUNTRY_ONLY"));
    }

    @Test
    @DisplayName("The one country can still be edited")
    void theCountryCanBeEdited() throws Exception {
        long id = allCountries().getFirst().id();

        mockMvc.perform(put("/api/v1/countries/{id}", id).header(AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(countryJson("HN", "Honduras", "HNL", "America/Tegucigalpa", "RTN", "HN_SAR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isoCode").value("HN"));
    }

    private static String countryJson(String iso, String name, String currency, String zone, String label,
                                      String provider) {
        return """
                {"isoCode":"%s","name":"%s","currency":"%s","timeZone":"%s","taxIdLabel":"%s",
                 "fiscalProvider":"%s","active":true}""".formatted(iso, name, currency, zone, label, provider);
    }

    private List<CountryView> allCountries() {
        return countries.list(Pageable.unpaged()).getContent();
    }

    private String bearer() {
        return "Bearer " + token;
    }
}
