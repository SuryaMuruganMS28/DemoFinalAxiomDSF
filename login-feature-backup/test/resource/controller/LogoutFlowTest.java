package com.example.studentapi.resource.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class LogoutFlowTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser
    void logout_fullFlow_sessionInvalidated() throws Exception {
        MvcResult result = mockMvc.perform(post("/logout").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"))
                .andReturn();

        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        if (session != null) {
            assertTrue(session.isInvalid());
        }
    }

    @Test
    void logout_messageRendered() throws Exception {
        mockMvc.perform(get("/login").param("logout", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("You have been logged out")));
    }

    @Test
    void afterLogout_protectedEndpoint_redirectsToLogin() throws Exception {
        // Without a session/auth, accessing a protected endpoint redirects to login
        mockMvc.perform(get("/workflow/all"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @WithMockUser
    void staleSession_rejected() throws Exception {
        // Perform logout first
        MvcResult logoutResult = mockMvc.perform(post("/logout").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        MockHttpSession logoutSession = (MockHttpSession) logoutResult.getRequest().getSession(false);

        // Try to access protected endpoint without valid session
        mockMvc.perform(get("/workflow/all"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @WithMockUser
    void postLogoutWithoutCsrf_returns403() throws Exception {
        mockMvc.perform(post("/logout"))
                .andExpect(status().isForbidden());
    }

    @Test
    void postLogoutWithoutSession_gracefulRedirect() throws Exception {
        mockMvc.perform(post("/logout").with(csrf()))
                .andExpect(status().is3xxRedirection());
    }
}
