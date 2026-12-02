package com.nhomcu.exchange.backend.modules.flow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import com.fasterxml.jackson.databind.JsonNode;
import com.nhomcu.exchange.backend.modules.chat.repository.ChatMessageRepository;
import com.nhomcu.exchange.backend.modules.chat.repository.ConversationRepository;
import com.nhomcu.exchange.backend.modules.notification.model.Notification;

class ChatConversationIntegrationTest extends BackendFlowIntegrationTestSupport {

    @Autowired
    private ConversationRepository conversationRepository;

    @Autowired
    private ChatMessageRepository chatMessageRepository;

    @Test
    void startsAnItemConversationWithoutOfferOrExchangeDeal() throws Exception {
        String response = mockMvc.perform(post("/api/conversations")
                        .with(user(requester.getUsername()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetItemId\":" + requestedItem.getItemId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.otherUserId").value(receiver.getId()))
                .andExpect(jsonPath("$.data.targetItemTitle").value(requestedItem.getTitle()))
                .andExpect(jsonPath("$.data.topic").value(requestedItem.getTitle()))
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode conversationIdNode = objectMapper.readTree(response).path("data").path("conversationId");
        long conversationId = conversationIdNode.asLong();

        assertEquals(1, conversationRepository.findAllByParticipant(requester.getId()).size());
        assertEquals(0, dealRepository.count());

        mockMvc.perform(get("/api/conversations").with(user(requester.getUsername())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].topic").value(requestedItem.getTitle()));
        mockMvc.perform(get("/api/conversations").with(user(receiver.getUsername())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].topic").value(requestedItem.getTitle()));

        mockMvc.perform(post("/api/conversations")
                        .with(user(requester.getUsername()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetItemId\":" + requestedItem.getItemId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.conversationId").value(conversationId));

        mockMvc.perform(post("/api/conversations/{conversationId}/messages", conversationId)
                        .with(user(requester.getUsername()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Tôi muốn trao đổi về món đồ này.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.conversationId").value(conversationId))
                .andExpect(jsonPath("$.data.receiverId").value(receiver.getId()));

        assertEquals(1, chatMessageRepository.findByConversationIdOrderBySentAtAscMessageIdAsc(conversationId).size());
        var notifications = notificationRepository.findByUserIdOrderByCreatedAtDesc(receiver.getId());
        assertEquals(1, notifications.size());
        Notification notification = notifications.get(0);
        assertEquals("NEW_MESSAGE", notification.getType());
        assertEquals(conversationId, notification.getReferenceId());
        assertEquals("@" + requester.getUsername() + " nhắn về " + requestedItem.getTitle(),
                notification.getTitle());
        assertEquals("Tôi muốn trao đổi về món đồ này.", notification.getContent());
        assertEquals(0, dealRepository.count());
    }
}
