package com.carle7.portfoliotracker.auth;

import com.carle7.portfoliotracker.DatabaseTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class AccessControlTest extends DatabaseTestSupport {

    @Autowired MockMvc mvc;

    private static RequestPostProcessor as(String role) {
        return oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Test
    void loggedOutGetsUnauthorizedFromTheApiButCanReadStatus() throws Exception {
        mvc.perform(get("/api/portfolios")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/status")).andExpect(status().isOk()).andExpect(jsonPath("$.user").doesNotExist());
    }

    @Test
    void aStandardUserCannotUseAdministratorEndpoints() throws Exception {
        mvc.perform(get("/api/auth/status").with(as("USER"))).andExpect(jsonPath("$.user.role").value("USER"));
        mvc.perform(get("/api/users").with(as("USER"))).andExpect(status().isForbidden());
        mvc.perform(put("/api/securities/1").with(as("USER")).with(csrf())).andExpect(status().isForbidden());
    }

    @Test
    void anAdministratorCanListUsers() throws Exception {
        mvc.perform(get("/api/auth/status").with(as("ADMIN"))).andExpect(jsonPath("$.user.role").value("ADMIN"));
        mvc.perform(get("/api/users").with(as("ADMIN"))).andExpect(status().isOk());
    }

    @Test
    void theOldPasswordLoginIsGone() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/login")
                .param("username", "x").param("password", "y").with(csrf())).andExpect(status().is4xxClientError());
    }
}
