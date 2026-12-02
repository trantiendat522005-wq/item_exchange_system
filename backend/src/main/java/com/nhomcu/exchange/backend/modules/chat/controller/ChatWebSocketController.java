package com.nhomcu.exchange.backend.modules.chat.controller;

import java.time.LocalDateTime;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;

import com.nhomcu.exchange.backend.modules.chat.dto.SendMessageRequest;
import com.nhomcu.exchange.backend.modules.chat.model.ChatMessage;
import com.nhomcu.exchange.backend.modules.chat.model.Conversation;
import com.nhomcu.exchange.backend.modules.chat.repository.ChatMessageRepository;
import com.nhomcu.exchange.backend.modules.chat.repository.ConversationRepository;
import com.nhomcu.exchange.backend.modules.notification.service.NotificationService;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;

@Controller
public class ChatWebSocketController {
    // Ghi nhận lỗi giao tin nhắn qua WebSocket mà không chặn giao dịch đã lưu.
    private static final Logger logger = LoggerFactory.getLogger(ChatWebSocketController.class);

    private final ChatMessageRepository chatMessageRepository;
    private final ConversationRepository conversationRepository;
    private final NotificationService notificationService;
    private final UserRepository userRepository;
    private final SimpMessagingTemplate messagingTemplate;

    public ChatWebSocketController(
            ChatMessageRepository chatMessageRepository,
            ConversationRepository conversationRepository,
            NotificationService notificationService,
            UserRepository userRepository,
            SimpMessagingTemplate messagingTemplate) {
        this.chatMessageRepository = chatMessageRepository;
        this.conversationRepository = conversationRepository;
        this.notificationService = notificationService;
        this.userRepository = userRepository;
        this.messagingTemplate = messagingTemplate;
    }

    /** Nhận tin nhắn WebSocket, lưu dữ liệu và phát tin cho hai bên hội thoại. */
    @MessageMapping("/chat/{conversationId}")
    @Transactional
    public void send(
            @DestinationVariable Long conversationId,
            SendMessageRequest request,
            Authentication authentication) {
        if (authentication == null || request == null || request.getContent() == null
                || request.getContent().isBlank()) {
            throw new IllegalArgumentException("Authenticated user and message content are required.");
        }
        User sender = userRepository.findByUsername(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("User not found."));
        Conversation conversation = conversationRepository
                .findParticipantConversation(conversationId, sender.getId())
                .orElseThrow(() -> new IllegalArgumentException("Conversation not found."));
        Long receiverId = Objects.equals(conversation.getUserLowId(), sender.getId())
                ? conversation.getUserHighId() : conversation.getUserLowId();
        User receiver = userRepository.findById(receiverId)
                .orElseThrow(() -> new IllegalArgumentException("Receiver not found."));
        ChatMessage message = new ChatMessage();
        message.setConversationId(conversationId);
        message.setSenderId(sender.getId());
        message.setReceiverId(receiverId);
        message.setDealId(request.getDealId());
        message.setContent(request.getContent().trim());
        message.setMessageType(request.getMessageType() == null || request.getMessageType().isBlank()
                ? "TEXT" : request.getMessageType().trim());
        message.setIsRead(false);
        message.setSentAt(LocalDateTime.now());
        ChatMessage saved = chatMessageRepository.save(message);
        notificationService.createNewMessageNotification(
                receiver, sender, conversation, saved.getContent());
        try {
            messagingTemplate.convertAndSendToUser(receiver.getUsername(),
                    "/queue/conversations/" + conversationId, saved);
        } catch (MessageDeliveryException exception) {
            logger.error("Chat message was saved, but could not be delivered to its recipient.", exception);
        }
        try {
            messagingTemplate.convertAndSendToUser(sender.getUsername(),
                    "/queue/conversations/" + conversationId, saved);
        } catch (MessageDeliveryException exception) {
            logger.error("Chat message was saved, but could not be delivered to its sender.", exception);
        }
    }
}
