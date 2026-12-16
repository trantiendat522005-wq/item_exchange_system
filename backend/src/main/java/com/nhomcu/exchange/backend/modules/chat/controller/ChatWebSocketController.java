package com.nhomcu.exchange.backend.modules.chat.controller;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
@SuppressWarnings({ "rawtypes", "unchecked" })
public class ChatWebSocketController {
    private static final Logger logger = LoggerFactory.getLogger(ChatWebSocketController.class);

    private static final Pattern LAT_PATTERN =
            Pattern.compile("\"lat\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)");
    private static final Pattern LNG_PATTERN =
            Pattern.compile("\"lng\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)");
    private static final Pattern LABEL_KEY_PATTERN =
            Pattern.compile("\"label\"\\s*:\\s*\"");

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

        Optional senderOpt = userRepository.findByUsername(authentication.getName());
        if (senderOpt.isEmpty()) {
            throw new IllegalArgumentException("User not found.");
        }
        User sender = (User) senderOpt.get();

        Optional conversationOpt = conversationRepository
                .findParticipantConversation(conversationId, sender.getId());
        if (conversationOpt.isEmpty()) {
            throw new IllegalArgumentException("Conversation not found.");
        }
        Conversation conversation = (Conversation) conversationOpt.get();

        Long receiverId = Objects.equals(conversation.getUserLowId(), sender.getId())
                ? conversation.getUserHighId()
                : conversation.getUserLowId();

        Optional receiverOpt = userRepository.findById(receiverId);
        if (receiverOpt.isEmpty()) {
            throw new IllegalArgumentException("Receiver not found.");
        }
        User receiver = (User) receiverOpt.get();

        ExchangeDeal deal = validateAcceptedDeal(sender.getId(), receiverId, request.getDealId());

        String rawType = request.getMessageType();
        String messageType = (rawType == null || rawType.isBlank()) ? "TEXT" : rawType.trim().toUpperCase();
        String normalizedContent;
        if ("TEXT".equals(messageType)) {
            normalizedContent = request.getContent().trim();
        } else if ("LOCATION".equals(messageType)) {
            normalizedContent = validateAndNormalizeLocation(request.getContent());
        } else {
            throw new IllegalArgumentException("Loại tin nhắn không hợp lệ.");
        }

        ChatMessage message = new ChatMessage();
        message.setConversationId(conversationId);
        message.setSenderId(sender.getId());
        message.setReceiverId(receiverId);
        message.setDealId(deal.getDealId());
        message.setContent(normalizedContent);
        message.setMessageType(messageType);
        message.setIsRead(false);
        message.setSentAt(LocalDateTime.now());

        ChatMessage saved = chatMessageRepository.save(message);
        String preview = "LOCATION".equals(messageType)
                ? "📍 Đã chia sẻ điểm hẹn giao dịch"
                : saved.getContent();
        notificationService.createNewMessageNotification(receiver, sender, conversation, preview);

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
        Optional dealOpt = exchangeDealRepository.findById(dealId);
        if (dealOpt.isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy yêu cầu trao đổi #" + dealId + ".");
        }
        ExchangeDeal deal = (ExchangeDeal) dealOpt.get();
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

    private String validateAndNormalizeLocation(String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            throw new IllegalArgumentException("Thiếu tọa độ điểm hẹn.");
        }

        Matcher latMatcher = LAT_PATTERN.matcher(rawContent);
        Matcher lngMatcher = LNG_PATTERN.matcher(rawContent);
        if (!latMatcher.find() || !lngMatcher.find()) {
            throw new IllegalArgumentException("Tọa độ điểm hẹn không hợp lệ.");
        }

        double lat;
        double lng;
        try {
            lat = Double.parseDouble(latMatcher.group(1));
            lng = Double.parseDouble(lngMatcher.group(1));
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Tọa độ điểm hẹn không phải dạng số hợp lệ.");
        }

        if (Double.isNaN(lat) || Double.isInfinite(lat) || lat < -90.0 || lat > 90.0
                || Double.isNaN(lng) || Double.isInfinite(lng) || lng < -180.0 || lng > 180.0) {
            throw new IllegalArgumentException("Giá trị kinh độ/vĩ độ vượt ngoài phạm vi hợp lệ.");
        }

        String label = extractLabel(rawContent);
        if (label.isEmpty()) {
            label = "Điểm hẹn giao dịch";
        }
        if (label.length() > 160) {
            label = label.substring(0, 160);
        }

        double cleanLat = Math.round(lat * 1_000_000.0) / 1_000_000.0;
        double cleanLng = Math.round(lng * 1_000_000.0) / 1_000_000.0;
        return "{\"lat\":" + cleanLat + ",\"lng\":" + cleanLng
                + ",\"label\":\"" + escapeJson(label) + "\"}";
    }

    private String extractLabel(String rawContent) {
        Matcher matcher = LABEL_KEY_PATTERN.matcher(rawContent);
        if (!matcher.find()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        boolean escaped = false;
        for (int i = matcher.end(); i < rawContent.length(); i++) {
            char c = rawContent.charAt(i);
            if (escaped) {
                if (c == '"' || c == '\\' || c == '/') {
                    sb.append(c);
                } else if (c == 'n') {
                    sb.append('\n');
                } else if (c == 'r') {
                    sb.append('\r');
                } else if (c == 't') {
                    sb.append('\t');
                } else if (c == 'u' && i + 4 < rawContent.length()) {
                    String hex = rawContent.substring(i + 1, i + 5);
                    try {
                        sb.append((char) Integer.parseInt(hex, 16));
                    } catch (NumberFormatException ex) {
                        sb.append("\\u").append(hex);
                    }
                    i += 4;
                } else {
                    sb.append(c);
                }
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (c == '"') {
                break;
            } else {
                sb.append(c);
            }
        }
        return sb.toString().trim();
    }

    private String escapeJson(String text) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\') {
                sb.append("\\\\");
            } else if (c == '"') {
                sb.append("\\\"");
            } else if (c == '\n') {
                sb.append("\\n");
            } else if (c == '\r') {
                sb.append("\\r");
            } else if (c == '\t') {
                sb.append("\\t");
            } else if (c < 0x20) {
                sb.append(' ');
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}