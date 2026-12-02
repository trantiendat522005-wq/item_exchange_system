package com.nhomcu.exchange.backend.modules.chat.controller;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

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
import com.nhomcu.exchange.backend.modules.chat.repository.ConversationRepository;
import com.nhomcu.exchange.backend.modules.chat.repository.ChatMessageRepository;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;
import com.nhomcu.exchange.backend.modules.notification.service.NotificationService;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api")
public class ChatController {

    private final ChatMessageRepository chatMessageRepository;
    private final ConversationRepository conversationRepository;
    private final ItemRepository itemRepository;
    private final NotificationService notificationService;
    private final UserRepository userRepository;

    public ChatController(
            ChatMessageRepository chatMessageRepository,
            ConversationRepository conversationRepository,
            ItemRepository itemRepository,
            NotificationService notificationService,
            UserRepository userRepository) {
        this.chatMessageRepository = chatMessageRepository;
        this.conversationRepository = conversationRepository;
        this.itemRepository = itemRepository;
        this.notificationService = notificationService;
        this.userRepository = userRepository;
    }

    private User getCurrentUser(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            throw new IllegalArgumentException("Chưa xác thực người dùng");
        }
        return userRepository.findByUsername(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng hiện tại"));
    }

    /** Trả về các cuộc hội thoại, tin nhắn mới nhất và người trò chuyện của người dùng hiện tại. */
    @GetMapping("/conversations")
    public ResponseEntity<List<Map<String, Object>>> getConversations(Authentication authentication) {
        User currentUser = getCurrentUser(authentication);
        List<ChatMessage> allMessages = chatMessageRepository.findAllByParticipant(currentUser.getId());

        Map<Long, ChatMessage> latestByPartner = new LinkedHashMap<>();
        for (ChatMessage msg : allMessages) {
            Long partnerId = Objects.equals(msg.getSenderId(), currentUser.getId())
                    ? msg.getReceiverId()
                    : msg.getSenderId();
            if (partnerId != null && !latestByPartner.containsKey(partnerId)) {
                latestByPartner.put(partnerId, msg);
            }
        }

        List<Map<String, Object>> conversations = new ArrayList<>();
        for (Conversation conversation : conversationRepository.findAllByParticipant(currentUser.getId())) {
            Long partnerId = conversation.getUserLowId().equals(currentUser.getId())
                    ? conversation.getUserHighId() : conversation.getUserLowId();
            Optional<User> partnerOpt = userRepository.findById(partnerId);
            List<ChatMessage> latest = chatMessageRepository
                    .findFirst10ByConversationIdOrderBySentAtDescMessageIdDesc(conversation.getConversationId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("conversationId", String.valueOf(conversation.getConversationId()));
            item.put("otherUserId", partnerId);
            item.put("otherUsername", partnerOpt.map(User::getUsername).orElse("user_" + partnerId));
            item.put("otherFullName", partnerOpt.map(User::getFullName).orElse("Người dùng #" + partnerId));
            item.put("topic", conversation.getTopic());
            item.put("lastMessage", latest.isEmpty() ? null : latest.get(0).getContent());
            item.put("lastSentAt", latest.isEmpty() ? conversation.getCreatedAt() : latest.get(0).getSentAt());
            conversations.add(item);
        }
        for (Map.Entry<Long, ChatMessage> entry : latestByPartner.entrySet()) {
            Long partnerId = entry.getKey();
            boolean alreadyListed = conversations.stream().anyMatch(value ->
                    Objects.equals(value.get("otherUserId"), partnerId));
            if (alreadyListed) continue;
            ChatMessage lastMsg = entry.getValue();
            Optional<User> partnerOpt = userRepository.findById(partnerId);

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("conversationId", String.valueOf(partnerId));
            item.put("otherUserId", partnerId);
            item.put("otherUsername", partnerOpt.map(User::getUsername).orElse("user_" + partnerId));
            item.put("otherFullName", partnerOpt.map(User::getFullName).orElse("Người dùng #" + partnerId));
            item.put("lastMessage", lastMsg.getContent());
            item.put("lastSentAt", lastMsg.getSentAt());
            conversations.add(item);
        }

        return ResponseEntity.ok(conversations);
    }

    /** Bắt đầu hoặc tái sử dụng hội thoại cho món đồ mà người dùng đang xem. */
    @PostMapping("/conversations")
    @Transactional
    public ResponseEntity<?> startConversation(
            @Valid @RequestBody StartConversationRequest request,
            Authentication authentication) {
        try {
            User currentUser = getCurrentUser(authentication);
            Item targetItem = itemRepository.findById(request.targetItemId())
                    .orElseThrow(() -> new IllegalArgumentException("Món đồ không còn tồn tại."));
            if (targetItem.getUserId() == null || Objects.equals(targetItem.getUserId(), currentUser.getId())) {
                throw new IllegalArgumentException("Bạn không thể bắt đầu hội thoại với món đồ của chính mình.");
            }
            if (!"AVAILABLE".equalsIgnoreCase(targetItem.getStatus())) {
                throw new IllegalArgumentException("Món đồ này không còn khả dụng.");
            }

            User partner = userRepository.findById(targetItem.getUserId())
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy chủ sở hữu món đồ."));
            Conversation conversation = getOrCreateConversation(currentUser, partner, targetItem.getTitle());

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("conversationId", conversation.getConversationId());
            response.put("otherUserId", partner.getId());
            response.put("otherUsername", partner.getUsername());
            response.put("otherFullName", partner.getFullName());
            response.put("targetItemId", targetItem.getItemId());
            response.put("targetItemTitle", targetItem.getTitle());
            response.put("topic", conversation.getTopic());
            return ResponseEntity.ok(ApiResponse.success(response, "Hội thoại đã sẵn sàng."));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, ex.getMessage(), null));
        }
    }

    /** Lấy lịch sử tin nhắn; chỉ cho phép người tham gia hội thoại truy cập. */
    @GetMapping("/conversations/{conversationId}/messages")
    public ResponseEntity<?> getMessages(
            @PathVariable String conversationId,
            Authentication authentication) {
        try {
            User currentUser = getCurrentUser(authentication);
            Long requestedConversationId = Long.parseLong(conversationId.trim());
            Optional<Conversation> conversation = conversationRepository
                    .findParticipantConversation(requestedConversationId, currentUser.getId());
            if (conversation.isPresent()) {
                return ResponseEntity.ok(chatMessageRepository
                        .findByConversationIdOrderBySentAtAscMessageIdAsc(requestedConversationId));
            }
            Long otherUserId = requestedConversationId;
            List<ChatMessage> history = chatMessageRepository.findConversationMessages(
                    currentUser.getId(), otherUserId);
            return ResponseEntity.ok(history);
        } catch (NumberFormatException ex) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(400, "conversationId không hợp lệ", ex.getMessage()));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error(400, ex.getMessage(), null));
        }
    }

    /** Gửi tin nhắn trong hội thoại đã xác thực và tạo thông báo cho người nhận. */
    @PostMapping("/conversations/{conversationId}/messages")
    @Transactional
    public ResponseEntity<?> sendConversationMessage(
            @PathVariable Long conversationId,
            @Valid @RequestBody SendMessageRequest request,
            Authentication authentication) {
        try {
            User sender = getCurrentUser(authentication);
            Conversation conversation = conversationRepository
                    .findParticipantConversation(conversationId, sender.getId())
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy hội thoại hoặc bạn không có quyền truy cập."));
            Long receiverId = conversation.getUserLowId().equals(sender.getId())
                    ? conversation.getUserHighId() : conversation.getUserLowId();
            User receiver = userRepository.findById(receiverId)
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người nhận."));
            ChatMessage message = createMessage(sender.getId(), receiverId, conversationId, request);
            ChatMessage saved = chatMessageRepository.save(message);
            notificationService.createNewMessageNotification(
                    receiver, sender, conversation, saved.getContent());
            return ResponseEntity.ok(ApiResponse.success(saved, "Gửi tin nhắn thành công"));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, ex.getMessage(), null));
        }
    }

    /** Gửi tin nhắn trực tiếp và tự động tạo hội thoại nếu chưa tồn tại. */
    @PostMapping("/messages")
    @Transactional
    public ResponseEntity<ApiResponse<ChatMessage>> sendMessage(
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
            User receiver = userRepository.findById(receiverId)
                    .orElseThrow(() -> new IllegalArgumentException("Người nhận không tồn tại"));
            Conversation conversation = getOrCreateConversation(sender, receiver, null);
            ChatMessage saved = chatMessageRepository.save(
                    createMessage(sender.getId(), receiverId, conversation.getConversationId(), request));
            notificationService.createNewMessageNotification(
                    receiver, sender, conversation, saved.getContent());
            return ResponseEntity.ok(ApiResponse.success(saved, "Gửi tin nhắn thành công"));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(400, ex.getMessage(), null));
        }
    }

    private Conversation getOrCreateConversation(User firstUser, User secondUser, String topic) {
        Long userLowId = Math.min(firstUser.getId(), secondUser.getId());
        Long userHighId = Math.max(firstUser.getId(), secondUser.getId());
        Conversation conversation = conversationRepository
                .findByUserLowIdAndUserHighId(userLowId, userHighId)
                .orElseGet(() -> {
                    Conversation created = new Conversation();
                    created.setUserLowId(userLowId);
                    created.setUserHighId(userHighId);
                    return conversationRepository.save(created);
                });
        if (topic != null && !topic.isBlank() && !topic.equals(conversation.getTopic())) {
            conversation.setTopic(topic);
            conversation = conversationRepository.save(conversation);
        }
        return conversation;
    }

    private ChatMessage createMessage(
            Long senderId, Long receiverId, Long conversationId, SendMessageRequest request) {
        ChatMessage message = new ChatMessage();
        message.setSenderId(senderId);
        message.setReceiverId(receiverId);
        message.setConversationId(conversationId);
        message.setDealId(request.getDealId());
        message.setMessageType(request.getMessageType() != null && !request.getMessageType().isBlank()
                ? request.getMessageType().trim() : "TEXT");
        message.setContent(request.getContent().trim());
        message.setIsRead(false);
        message.setSentAt(LocalDateTime.now());
        return message;
    }
}
