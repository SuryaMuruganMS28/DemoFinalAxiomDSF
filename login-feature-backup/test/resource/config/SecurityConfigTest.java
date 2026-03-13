package com.example.studentapi.resource.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class SecurityConfigTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext context;

    @Test
    void securityFilterChainBeanExists() {
        assertNotNull(context.getBean(SecurityFilterChain.class));
    }

    @Test
    void passwordEncoderBeanExists() {
        PasswordEncoder encoder = context.getBean(PasswordEncoder.class);
        assertNotNull(encoder);
        assertInstanceOf(BCryptPasswordEncoder.class, encoder);
    }

    @Test
    void getLogin_returns200() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk());
    }

    @Test
    void unauthenticated_protectedEndpoint_redirectsToLogin() throws Exception {
        mockMvc.perform(get("/workspace/create"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void authenticated_protectedEndpoint_returns2xxOr3xx() throws Exception {
        // With a mock user, the request should not redirect to login
        mockMvc.perform(get("/workflow/all").with(user("admin")))
                .andExpect(status().isOk());
    }

    @Test
    void validLogin_redirectsToRoot() throws Exception {
        // First, the admin user must exist via UserSeeder (runs on context load)
        mockMvc.perform(post("/login")
                        .param("username", "admin")
                        .param("password", "admin123")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));
    }

    @Test
    void invalidLogin_redirectsToLoginError() throws Exception {
        mockMvc.perform(post("/login")
                        .param("username", "admin")
                        .param("password", "wrongpassword")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?error"));
    }

    @Test
    @WithMockUser
    void logout_redirectsToLoginLogout() throws Exception {
        mockMvc.perform(post("/logout").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"));
    }

    @Test
    void staticCss_accessible() throws Exception {
        mockMvc.perform(get("/css/login.css"))
                .andExpect(status().isOk());
    }

    @Test
    void swaggerUi_accessible() throws Exception {
        // Swagger UI should be accessible without authentication (permitAll)
        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk());
    }

    @Test
    void postLoginWithoutCsrf_returns403() throws Exception {
        mockMvc.perform(post("/login")
                        .param("username", "admin")
                        .param("password", "admin123"))
                .andExpect(status().isForbidden());
    }

    @Test
    void apiDocs_accessible() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk());
    }

    @Test
    void workspaceEndpoint_requiresAuth() throws Exception {
        mockMvc.perform(get("/workspace/create"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    void workflowEndpoint_requiresAuth() throws Exception {
        mockMvc.perform(get("/workflow/all"))
                .andExpect(status().is3xxRedirection());
    }
}
