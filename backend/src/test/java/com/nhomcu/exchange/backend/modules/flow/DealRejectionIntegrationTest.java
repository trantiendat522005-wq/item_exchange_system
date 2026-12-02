package com.nhomcu.exchange.backend.modules.flow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import com.nhomcu.exchange.backend.modules.notification.model.Notification;

class DealRejectionIntegrationTest extends BackendFlowIntegrationTestSupport {

    @Test
    void receiverRejectsDealAndPersistsRejectionWithoutChangingItemAvailability() throws Exception {
        long dealId = createDeal();

        mockMvc.perform(post("/api/deals/{dealId}/reject", dealId)
                        .with(user(receiver.getUsername())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"));

        assertEquals("REJECTED", dealRepository.findById(dealId).orElseThrow().getStatus());
        assertEquals("AVAILABLE", itemRepository.findById(offeredItem.getItemId()).orElseThrow().getStatus());
        assertEquals("AVAILABLE", itemRepository.findById(requestedItem.getItemId()).orElseThrow().getStatus());

        Notification notification = notificationRepository
                .findByUserIdOrderByCreatedAtDesc(requester.getId()).get(0);
        assertEquals("DEAL_REJECTED", notification.getType());
        assertEquals(dealId, notification.getReferenceId());
    }
}
