package com.medinasystems.pos.support;

import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

/** Sign-in and token helpers for the integration tests that call the API through MockMvc. */
public final class MockMvcSessions {

    private MockMvcSessions() {
    }

    public static ResultActions login(MockMvc mockMvc, String username, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password)));
    }

    /** Signs in with {@link TestData#PASSWORD} and returns the access token. */
    public static String accessToken(MockMvc mockMvc, String username) throws Exception {
        return read(login(mockMvc, username, TestData.PASSWORD).andExpect(status().isOk()), "$.accessToken");
    }

    public static ResultActions refresh(MockMvc mockMvc, String refreshToken) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content(tokenBody(refreshToken)));
    }

    public static ResultActions logout(MockMvc mockMvc, String refreshToken) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON)
                .content(tokenBody(refreshToken)));
    }

    /** Adds the user's access token to a request. */
    public static MockHttpServletRequestBuilder as(String accessToken, MockHttpServletRequestBuilder request) {
        return request.header(AUTHORIZATION, "Bearer " + accessToken);
    }

    public static String read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
    }

    private static String tokenBody(String refreshToken) {
        return "{\"refreshToken\":\"%s\"}".formatted(refreshToken);
    }
}
