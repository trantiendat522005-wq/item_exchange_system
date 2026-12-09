package com.nhomcu.exchange.backend.suite;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import jakarta.servlet.Filter;

@SpringBootTest
class AuthCorsDiagnosticTest {

    private static final String VERCEL_ORIGIN = "https://tradehub-frontend-gamma.vercel.app";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter springSecurityFilterChain;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(springSecurityFilterChain)
                .build();
    }

    @Test
    void test1_corsPreflightFromVercelMustPass() throws Exception {
        mockMvc.perform(options("/api/auth/login")
                .header("Origin", VERCEL_ORIGIN)
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "Content-Type,Authorization"))
            .andDo(print())
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin", VERCEL_ORIGIN));
    }

    @Test
    void test2_loginEndpointMustReturnCorsHeaderAndNot500() throws Exception {
        String body = """
                {
                  "username": "pgaming251@gmail.com",
                  "password": "wrong-password-for-test"
                }
                """;

        mockMvc.perform(post("/api/auth/login")
                .header("Origin", VERCEL_ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andDo(print())
            .andExpect(result -> assertNotEquals(500, result.getResponse().getStatus()))
            .andExpect(header().string("Access-Control-Allow-Origin", VERCEL_ORIGIN));
    }
}