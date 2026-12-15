package com.nhomcu.exchange.backend.modules.chat.controller;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;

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
import com.nhomcu.exchange.backend.modules.deal.model.ExchangeDeal;
import com.nhomcu.exchange.backend.modules.deal.repository.ExchangeDealRepository;
import com.nhomcu.exchange.backend.modules.notification.service.NotificationService;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;

@Controller
public class ChatWebSocketController {
    // Ghi nhận lỗi giao tin nhắn qua WebSocket mà không chặn giao dịch đã lưu.
    private static final Logger logger = LoggerFactory.getLogger(ChatWebSocketController.class);

    private final ChatMessageRepository chatMessageRepository;
    private final ConversationRepository conversationRepository;
    private final ExchangeDealRepository exchangeDealRepository;
    private final NotificationService notificationService;
    private final UserRepository userRepository;
    private final SimpMessagingTemplate messagingTemplate;

    public ChatWebSocketController(
            ChatMessageRepository chatMessageRepository,
            ConversationRepository conversationRepository,
            ExchangeDealRepository exchangeDealRepository,
            NotificationService notificationService,
            UserRepository userRepository,
            SimpMessagingTemplate messagingTemplate) {
        this.chatMessageRepository = chatMessageRepository;
        this.conversationRepository = conversationRepository;
        this.exchangeDealRepository = exchangeDealRepository;
        this.notificationService = notificationService;
        this.userRepository = userRepository;
        this.messagingTemplate = messagingTemplate;
    }

    /** Nhận tin nhắn WebSocket, xác thực Deal đã ACCEPTED rồi mới lưu và phát tin cho hai bên. */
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

        Optional<User> senderOpt = userRepository.findByUsername(authentication.getName());
        if (senderOpt.isEmpty()) {
            throw new IllegalArgumentException("User not found.");
        }
        User sender = senderOpt.get();

        Optional<Conversation> conversationOpt = conversationRepository
                .findParticipantConversation(conversationId, sender.getId());
        if (conversationOpt.isEmpty()) {
            throw new IllegalArgumentException("Conversation not found.");
        }
        Conversation conversation = conversationOpt.get();

        Long receiverId = Objects.equals(conversation.getUserLowId(), sender.getId())
                ? conversation.getUserHighId()
                : conversation.getUserLowId();

        Optional<User> receiverOpt = userRepository.findById(receiverId);
        if (receiverOpt.isEmpty()) {
            throw new IllegalArgumentException("Receiver not found.");
        }
        User receiver = receiverOpt.get();

        ExchangeDeal deal = validateAcceptedDeal(sender.getId(), receiverId, request.getDealId());

        ChatMessage message = new ChatMessage();
        message.setConversationId(conversationId);
        message.setSenderId(sender.getId());
        message.setReceiverId(receiverId);
        message.setDealId(deal.getDealId());
        message.setContent(request.getContent().trim());
        message.setMessageType("TEXT");
        message.setIsRead(false);
        message.setSentAt(LocalDateTime.now());

        ChatMessage saved = chatMessageRepository.save(message);
        notificationService.createNewMessageNotification(
                receiver, sender, conversation, saved.getContent());

        try {
            messagingTemplate.convertAndSendToUser(
                    receiver.getUsername(),
                    "/queue/conversations/" + conversationId,
                    saved);
        } catch (MessageDeliveryException exception) {
            logger.error("Chat message was saved, but could not be delivered to its recipient.", exception);
        }
        try {
            messagingTemplate.convertAndSendToUser(
                    sender.getUsername(),
                    "/queue/conversations/" + conversationId,
                    saved);
        } catch (MessageDeliveryException exception) {
            logger.error("Chat message was saved, but could not be delivered to its sender.", exception);
        }
    }

    private ExchangeDeal validateAcceptedDeal(Long senderId, Long receiverId, Long dealId) {
        if (dealId == null) {
            throw new IllegalStateException(
                    "Vui lòng chọn một yêu cầu trao đổi đã được chấp nhận để nhắn tin.");
        }
        Optional<ExchangeDeal> dealOpt = exchangeDealRepository.findById(dealId);
        if (dealOpt.isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy yêu cầu trao đổi #" + dealId + ".");
        }
        ExchangeDeal deal = dealOpt.get();
        boolean validPair = (Objects.equals(deal.getRequesterId(), senderId)
                && Objects.equals(deal.getReceiverId(), receiverId))
                || (Objects.equals(deal.getRequesterId(), receiverId)
                        && Objects.equals(deal.getReceiverId(), senderId));
        if (!validPair) {
            throw new IllegalStateException("Yêu cầu trao đổi này không thuộc cuộc hội thoại giữa hai bạn.");
        }
        if (!"ACCEPTED".equalsIgnoreCase(deal.getStatus())) {
            throw new IllegalStateException(
                    "Yêu cầu trao đổi #" + dealId + " chưa được chủ sở hữu chấp nhận hoặc đã kết thúc, chưa thể nhắn tin.");
        }
        return deal;
    }
}