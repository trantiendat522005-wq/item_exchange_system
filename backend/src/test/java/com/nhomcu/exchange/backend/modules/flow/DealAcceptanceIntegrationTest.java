package com.nhomcu.exchange.backend.modules.flow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.nhomcu.exchange.backend.modules.chat.repository.ConversationRepository;
import com.nhomcu.exchange.backend.modules.deal.model.ExchangeDeal;
import com.nhomcu.exchange.backend.modules.notification.model.Notification;

class DealAcceptanceIntegrationTest extends BackendFlowIntegrationTestSupport {

    @Autowired
    private ConversationRepository conversationRepository;

    @Test
    void receiverAcceptsDealAndPersistsTradingStateConversationAndNotification() throws Exception {
        long dealId = createDeal();

        mockMvc.perform(post("/api/deals/{dealId}/accept", dealId)
                        .with(user(receiver.getUsername())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.data.conversationId").isNumber());

        ExchangeDeal persisted = dealRepository.findById(dealId).orElseThrow();
        assertEquals("ACCEPTED", persisted.getStatus());
        assertEquals("TRADING", itemRepository.findById(offeredItem.getItemId()).orElseThrow().getStatus());
        assertEquals("TRADING", itemRepository.findById(requestedItem.getItemId()).orElseThrow().getStatus());
        assertEquals(1, conversationRepository.count());

        Notification notification = notificationRepository
                .findByUserIdOrderByCreatedAtDesc(requester.getId()).get(0);
        assertEquals("DEAL_ACCEPTED", notification.getType());
        assertEquals(dealId, notification.getReferenceId());
        assertNotNull(notification.getCreatedAt());
    }
}
