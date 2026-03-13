package com.example.studentapi.resource;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class RegressionSmokeTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void contextLoads() {
        // Verifies full application context loads with security auto-configuration
    }

    @Test
    void withMockUser_protectedEndpoint_returns200() throws Exception {
        mockMvc.perform(get("/workflow/all").with(user("admin")))
                .andExpect(status().isOk());
    }

    @Test
    void withoutAuth_protectedEndpoint_redirects() throws Exception {
        mockMvc.perform(get("/workflow/all"))
                .andExpect(status().is3xxRedirection());
    }
}
