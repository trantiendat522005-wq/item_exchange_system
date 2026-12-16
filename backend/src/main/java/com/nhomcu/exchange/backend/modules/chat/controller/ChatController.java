package com.nhomcu.exchange.backend.modules.chat.controller;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nhomcu.exchange.backend.common.ApiResponse;
import com.nhomcu.exchange.backend.modules.chat.dto.SendMessageRequest;
import com.nhomcu.exchange.backend.modules.chat.dto.StartConversationRequest;
import com.nhomcu.exchange.backend.modules.chat.model.ChatMessage;
import com.nhomcu.exchange.backend.modules.chat.model.Conversation;
import com.nhomcu.exchange.backend.modules.chat.repository.ChatMessageRepository;
import com.nhomcu.exchange.backend.modules.chat.repository.ConversationRepository;
import com.nhomcu.exchange.backend.modules.deal.model.ExchangeDeal;
import com.nhomcu.exchange.backend.modules.deal.repository.ExchangeDealRepository;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;
import com.nhomcu.exchange.backend.modules.notification.service.NotificationService;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api")
@SuppressWarnings({ "rawtypes", "unchecked" })
public class ChatController {

    private static final String HIDDEN_LOCATION_JSON =
            "{\"hidden\":true,\"label\":\"Điểm hẹn đã được ẩn sau khi giao dịch kết thúc.\"}";

    private static final Pattern LAT_PATTERN =
            Pattern.compile("\"lat\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)");
    private static final Pattern LNG_PATTERN =
            Pattern.compile("\"lng\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)");
    private static final Pattern LABEL_KEY_PATTERN =
            Pattern.compile("\"label\"\\s*:\\s*\"");

    private final ChatMessageRepository chatMessageRepository;
    private final ConversationRepository conversationRepository;
    private final ExchangeDealRepository exchangeDealRepository;
    private final ItemRepository itemRepository;
    private final NotificationService notificationService;
    private final UserRepository userRepository;

    @PersistenceContext
    private EntityManager entityManager;

    public ChatController(
            ChatMessageRepository chatMessageRepository,
            ConversationRepository conversationRepository,
            ExchangeDealRepository exchangeDealRepository,
            ItemRepository itemRepository,
            NotificationService notificationService,
            UserRepository userRepository) {
        this.chatMessageRepository = chatMessageRepository;
        this.conversationRepository = conversationRepository;
        this.exchangeDealRepository = exchangeDealRepository;
        this.itemRepository = itemRepository;
        this.notificationService = notificationService;
        this.userRepository = userRepository;
    }

    private User getCurrentUser(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            throw new IllegalArgumentException("Chưa xác thực người dùng");
        }
        Optional userOpt = userRepository.findByUsername(authentication.getName());
        if (userOpt.isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy người dùng hiện tại");
        }
        return (User) userOpt.get();
    }

    private String formatPreviewContent(ChatMessage msg) {
        if (msg == null) {
            return null;
        }
        if ("LOCATION".equalsIgnoreCase(msg.getMessageType())) {
            return "📍 Đã chia sẻ điểm hẹn giao dịch";
        }
        return msg.getContent();
    }

    @GetMapping("/conversations")
    public ResponseEntity getConversations(Authentication authentication) {
        User currentUser = getCurrentUser(authentication);
        List allMessages = chatMessageRepository.findAllByParticipant(currentUser.getId());

        Map latestByPartner = new LinkedHashMap();
        for (int i = 0; i < allMessages.size(); i++) {
            ChatMessage msg = (ChatMessage) allMessages.get(i);
            Long partnerId = Objects.equals(msg.getSenderId(), currentUser.getId())
                    ? msg.getReceiverId()
                    : msg.getSenderId();
            if (partnerId != null && !latestByPartner.containsKey(partnerId)) {
                latestByPartner.put(partnerId, msg);
            }
        }

        List conversations = new ArrayList();
        List participantConversations = conversationRepository.findAllByParticipant(currentUser.getId());

        for (int i = 0; i < participantConversations.size(); i++) {
            Conversation conversation = (Conversation) participantConversations.get(i);
            Long partnerId = conversation.getUserLowId().equals(currentUser.getId())
                    ? conversation.getUserHighId()
                    : conversation.getUserLowId();

            Optional partnerOpt = userRepository.findById(partnerId);
            String partnerUsername = "user_" + partnerId;
            String partnerFullName = "Người dùng #" + partnerId;
            if (partnerOpt.isPresent()) {
                User partner = (User) partnerOpt.get();
                if (partner.getUsername() != null) {
                    partnerUsername = partner.getUsername();
                }
                if (partner.getFullName() != null) {
                    partnerFullName = partner.getFullName();
                }
            }

            List latest = chatMessageRepository
                    .findFirst10ByConversationIdOrderBySentAtDescMessageIdDesc(conversation.getConversationId());
            ChatMessage latestMsg = latest.isEmpty() ? null : (ChatMessage) latest.get(0);

            Map item = new LinkedHashMap();
            item.put("conversationId", String.valueOf(conversation.getConversationId()));
            item.put("otherUserId", partnerId);
            item.put("otherUsername", partnerUsername);
            item.put("otherFullName", partnerFullName);
            item.put("topic", conversation.getTopic());
            item.put("lastMessage", latestMsg == null ? null : formatPreviewContent(latestMsg));
            item.put("lastSentAt", latestMsg == null ? conversation.getCreatedAt() : latestMsg.getSentAt());
            conversations.add(item);
        }

        Object[] partnerIds = latestByPartner.keySet().toArray();
        for (int i = 0; i < partnerIds.length; i++) {
            Long partnerId = (Long) partnerIds[i];
            boolean alreadyListed = false;
            for (int j = 0; j < conversations.size(); j++) {
                Map existing = (Map) conversations.get(j);
                if (Objects.equals(existing.get("otherUserId"), partnerId)) {
                    alreadyListed = true;
                    break;
                }
            }
            if (alreadyListed) {
                continue;
            }

            ChatMessage lastMsg = (ChatMessage) latestByPartner.get(partnerId);
            Optional partnerOpt = userRepository.findById(partnerId);
            String partnerUsername = "user_" + partnerId;
            String partnerFullName = "Người dùng #" + partnerId;
            if (partnerOpt.isPresent()) {
                User partner = (User) partnerOpt.get();
                if (partner.getUsername() != null) {
                    partnerUsername = partner.getUsername();
                }
                if (partner.getFullName() != null) {
                    partnerFullName = partner.getFullName();
                }
            }

            Map item = new LinkedHashMap();
            item.put("conversationId", String.valueOf(partnerId));
            item.put("otherUserId", partnerId);
            item.put("otherUsername", partnerUsername);
            item.put("otherFullName", partnerFullName);
            item.put("lastMessage", formatPreviewContent(lastMsg));
            item.put("lastSentAt", lastMsg.getSentAt());
            conversations.add(item);
        }

        return ResponseEntity.ok(conversations);
    }

    @PostMapping("/conversations")
    @Transactional
    public ResponseEntity startConversation(
            @Valid @RequestBody StartConversationRequest request,
            Authentication authentication) {
        try {
            User currentUser = getCurrentUser(authentication);

            Optional targetItemOpt = itemRepository.findById(request.targetItemId());
            if (targetItemOpt.isEmpty()) {
                throw new IllegalArgumentException("Món đồ không còn tồn tại.");
            }
            Item targetItem = (Item) targetItemOpt.get();

            if (targetItem.getUserId() == null || Objects.equals(targetItem.getUserId(), currentUser.getId())) {
                throw new IllegalArgumentException("Bạn không thể bắt đầu hội thoại với món đồ của chính mình.");
            }

            Optional partnerOpt = userRepository.findById(targetItem.getUserId());
            if (partnerOpt.isEmpty()) {
                throw new IllegalArgumentException("Không tìm thấy chủ sở hữu món đồ.");
            }
            User partner = (User) partnerOpt.get();

            List userDeals = exchangeDealRepository
                    .findByRequesterIdOrReceiverIdOrderByCreatedAtDesc(currentUser.getId(), currentUser.getId());
            ExchangeDeal acceptedDeal = null;
            for (int i = 0; i < userDeals.size(); i++) {
                ExchangeDeal deal = (ExchangeDeal) userDeals.get(i);
                if ("ACCEPTED".equalsIgnoreCase(deal.getStatus())
                        && matchesPair(deal, currentUser.getId(), partner.getId())
                        && Objects.equals(deal.getTargetItemId(), targetItem.getItemId())) {
                    acceptedDeal = deal;
                    break;
                }
            }
            if (acceptedDeal == null) {
                throw new IllegalStateException(
                        "Bạn cần gửi yêu cầu trao đổi món đồ này và chờ chủ sở hữu chấp nhận trước khi nhắn tin.");
            }

            Conversation conversation = getOrCreateConversation(currentUser, partner, targetItem.getTitle());

            Map response = new LinkedHashMap();
            response.put("conversationId", conversation.getConversationId());
            response.put("dealId", acceptedDeal.getDealId());
            response.put("otherUserId", partner.getId());
            response.put("otherUsername", partner.getUsername());
            response.put("otherFullName", partner.getFullName());
            response.put("targetItemId", targetItem.getItemId());
            response.put("targetItemTitle", targetItem.getTitle());
            response.put("topic", conversation.getTopic());
            return ResponseEntity.ok(ApiResponse.success(response, "Hội thoại đã sẵn sàng."));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(403, ex.getMessage(), null));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, ex.getMessage(), null));
        }
    }

    @GetMapping("/conversations/{conversationId}/messages")
    public ResponseEntity getMessages(
            @PathVariable String conversationId,
            Authentication authentication) {
        try {
            User currentUser = getCurrentUser(authentication);
            Long requestedConversationId = Long.valueOf(conversationId.trim());
            Optional conversation = conversationRepository
                    .findParticipantConversation(requestedConversationId, currentUser.getId());
            List history;
            if (conversation.isPresent()) {
                history = chatMessageRepository
                        .findByConversationIdOrderBySentAtAscMessageIdAsc(requestedConversationId);
            } else {
                Long otherUserId = requestedConversationId;
                history = chatMessageRepository.findConversationMessages(
                        currentUser.getId(), otherUserId);
            }
            return ResponseEntity.ok(maskInactiveLocationMessages(history));
        } catch (NumberFormatException ex) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(400, "conversationId không hợp lệ", ex.getMessage()));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error(400, ex.getMessage(), null));
        }
    }

    @PostMapping("/conversations/{conversationId}/messages")
    @Transactional
    public ResponseEntity sendConversationMessage(
            @PathVariable Long conversationId,
            @Valid @RequestBody SendMessageRequest request,
            Authentication authentication) {
        try {
            User sender = getCurrentUser(authentication);
            Optional conversationOpt = conversationRepository
                    .findParticipantConversation(conversationId, sender.getId());
            if (conversationOpt.isEmpty()) {
                throw new IllegalArgumentException(
                        "Không tìm thấy hội thoại hoặc bạn không có quyền truy cập.");
            }
            Conversation conversation = (Conversation) conversationOpt.get();

            Long receiverId = conversation.getUserLowId().equals(sender.getId())
                    ? conversation.getUserHighId()
                    : conversation.getUserLowId();
            Optional receiverOpt = userRepository.findById(receiverId);
            if (receiverOpt.isEmpty()) {
                throw new IllegalArgumentException("Không tìm thấy người nhận.");
            }
            User receiver = (User) receiverOpt.get();

            ExchangeDeal deal = validateAcceptedDeal(sender.getId(), receiverId, request.getDealId());

            ChatMessage message = createMessage(sender.getId(), receiverId, conversationId, deal.getDealId(), request);
            ChatMessage saved = chatMessageRepository.save(message);
            notificationService.createNewMessageNotification(
                    receiver, sender, conversation, formatPreviewContent(saved));
            return ResponseEntity.ok(ApiResponse.success(saved, "Gửi tin nhắn thành công"));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(403, ex.getMessage(), null));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, ex.getMessage(), null));
        }
    }

    @PostMapping("/messages")
    @Transactional
    public ResponseEntity sendMessage(
            @Valid @RequestBody SendMessageRequest request,
            Authentication authentication) {
        try {
            User sender = getCurrentUser(authentication);
            Long receiverId = request.getReceiverId();

            if (receiverId == null) {
                return ResponseEntity.badRequest()
                        .body(ApiResponse.error(400, "receiverId không được để trống", null));
            }
            if (Objects.equals(sender.getId(), receiverId)) {
                return ResponseEntity.badRequest()
                        .body(ApiResponse.error(400, "Không thể gửi tin nhắn cho chính mình", null));
            }

            Optional receiverOpt = userRepository.findById(receiverId);
            if (receiverOpt.isEmpty()) {
                throw new IllegalArgumentException("Người nhận không tồn tại");
            }
            User receiver = (User) receiverOpt.get();

            ExchangeDeal deal = validateAcceptedDeal(sender.getId(), receiverId, request.getDealId());

            Conversation conversation = getOrCreateConversation(sender, receiver, null);
            ChatMessage saved = chatMessageRepository.save(
                    createMessage(sender.getId(), receiverId, conversation.getConversationId(), deal.getDealId(), request));
            notificationService.createNewMessageNotification(
                    receiver, sender, conversation, formatPreviewContent(saved));
            return ResponseEntity.ok(ApiResponse.success(saved, "Gửi tin nhắn thành công"));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(403, ex.getMessage(), null));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(400, ex.getMessage(), null));
        }
    }

    /** Ẩn tọa độ điểm hẹn khỏi JSON trả về khi Deal tương ứng không còn ở trạng thái ACCEPTED. */
    private List maskInactiveLocationMessages(List messages) {
        Map acceptedDealCache = new HashMap();
        for (int i = 0; i < messages.size(); i++) {
            ChatMessage msg = (ChatMessage) messages.get(i);
            if (!"LOCATION".equalsIgnoreCase(msg.getMessageType())) {
                continue;
            }
            Long dealId = msg.getDealId();
            boolean isAccepted = false;
            if (dealId != null) {
                if (acceptedDealCache.containsKey(dealId)) {
                    isAccepted = Boolean.TRUE.equals(acceptedDealCache.get(dealId));
                } else {
                    Optional dealOpt = exchangeDealRepository.findById(dealId);
                    if (dealOpt.isPresent()) {
                        ExchangeDeal deal = (ExchangeDeal) dealOpt.get();
                        isAccepted = "ACCEPTED".equalsIgnoreCase(deal.getStatus());
                    }
                    acceptedDealCache.put(dealId, isAccepted);
                }
            }
            if (!isAccepted) {
                if (entityManager != null && entityManager.contains(msg)) {
                    entityManager.detach(msg);
                }
                msg.setContent(HIDDEN_LOCATION_JSON);
            }
        }
        return messages;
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
        if (!matchesPair(deal, senderId, receiverId)) {
            throw new IllegalStateException("Yêu cầu trao đổi này không thuộc cuộc hội thoại giữa hai bạn.");
        }
        if (!"ACCEPTED".equalsIgnoreCase(deal.getStatus())) {
            throw new IllegalStateException(
                    "Yêu cầu trao đổi #" + dealId + " chưa được chủ sở hữu chấp nhận hoặc đã kết thúc, chưa thể nhắn tin.");
        }
        return deal;
    }

    private boolean matchesPair(ExchangeDeal deal, Long firstUserId, Long secondUserId) {
        return (Objects.equals(deal.getRequesterId(), firstUserId) && Objects.equals(deal.getReceiverId(), secondUserId))
                || (Objects.equals(deal.getRequesterId(), secondUserId) && Objects.equals(deal.getReceiverId(), firstUserId));
    }

    private Conversation getOrCreateConversation(User firstUser, User secondUser, String topic) {
        Long userLowId = Math.min(firstUser.getId(), secondUser.getId());
        Long userHighId = Math.max(firstUser.getId(), secondUser.getId());

        Optional existingOpt = conversationRepository
                .findByUserLowIdAndUserHighId(userLowId, userHighId);
        Conversation conversation;
        if (existingOpt.isPresent()) {
            conversation = (Conversation) existingOpt.get();
        } else {
            Conversation created = new Conversation();
            created.setUserLowId(userLowId);
            created.setUserHighId(userHighId);
            conversation = conversationRepository.save(created);
        }

        if (topic != null && !topic.isBlank() && !topic.equals(conversation.getTopic())) {
            conversation.setTopic(topic);
            conversation = conversationRepository.save(conversation);
        }
        return conversation;
    }

    private ChatMessage createMessage(
            Long senderId, Long receiverId, Long conversationId, Long dealId, SendMessageRequest request) {
        String rawType = request.getMessageType();
        String messageType = (rawType == null || rawType.isBlank()) ? "TEXT" : rawType.trim().toUpperCase();

        String normalizedContent;
        if ("TEXT".equals(messageType)) {
            if (request.getContent() == null || request.getContent().isBlank()) {
                throw new IllegalArgumentException("Nội dung tin nhắn không được để trống.");
            }
            normalizedContent = request.getContent().trim();
        } else if ("LOCATION".equals(messageType)) {
            normalizedContent = validateAndNormalizeLocation(request.getContent());
        } else {
            throw new IllegalArgumentException("Loại tin nhắn không được phép gửi từ phía người dùng.");
        }

        ChatMessage message = new ChatMessage();
        message.setSenderId(senderId);
        message.setReceiverId(receiverId);
        message.setConversationId(conversationId);
        message.setDealId(dealId);
        message.setMessageType(messageType);
        message.setContent(normalizedContent);
        message.setIsRead(false);
        message.setSentAt(LocalDateTime.now());
        return message;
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