package com.nhomcu.exchange.backend.modules.flow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.nhomcu.exchange.backend.modules.user.service.AdminManagementService;

class UserActivityIntegrationTest extends BackendFlowIntegrationTestSupport {

    @Autowired private AdminManagementService adminManagementService;

    @Test
    void pageHeartbeatMarksAccountOnline() throws Exception {
        assertEquals(0, adminManagementService.getDashboard().onlineAccountCount());

        mockMvc.perform(post("/api/users/me/activity")
                        .header("Authorization", "Bearer " + jwtTokenUtils.generateToken(requester.getUsername())))
                .andExpect(status().isOk());

        assertEquals(1, adminManagementService.getDashboard().onlineAccountCount());
        assertTrue(adminManagementService.getAccounts().stream()
                .filter(account -> account.userId().equals(requester.getId()))
                .findFirst()
                .orElseThrow()
                .online());
    }

    @Test
    void staleActivityDoesNotCountAsOnline() {
        requester.setLastActivityAt(LocalDateTime.now().minusMinutes(2));
        userRepository.saveAndFlush(requester);

        assertEquals(0, adminManagementService.getDashboard().onlineAccountCount());
        assertFalse(adminManagementService.getAccounts().stream()
                .filter(account -> account.userId().equals(requester.getId()))
                .findFirst()
                .orElseThrow()
                .online());
    }
}
