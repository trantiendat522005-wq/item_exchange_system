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
import com.nhomcu.exchange.backend.modules.chat.repository.ChatMessageRepository;
import com.nhomcu.exchange.backend.modules.chat.repository.ConversationRepository;
import com.nhomcu.exchange.backend.modules.deal.model.ExchangeDeal;
import com.nhomcu.exchange.backend.modules.deal.repository.ExchangeDealRepository;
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
    private final ExchangeDealRepository exchangeDealRepository;
    private final ItemRepository itemRepository;
    private final NotificationService notificationService;
    private final UserRepository userRepository;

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
        Optional<User> userOpt = userRepository.findByUsername(authentication.getName());
        if (userOpt.isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy người dùng hiện tại");
        }
        return userOpt.get();
    }

    /** Trả về các cuộc hội thoại, tin nhắn mới nhất và người trò chuyện của người dùng hiện tại. */
    @GetMapping("/conversations")
    public ResponseEntity<?> getConversations(Authentication authentication) {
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

        List<java.util.Map<String, Object>> conversations = new ArrayList<>();
        List<Conversation> participantConversations = conversationRepository.findAllByParticipant(currentUser.getId());

        for (Conversation conversation : participantConversations) {
            Long partnerId = conversation.getUserLowId().equals(currentUser.getId())
                    ? conversation.getUserHighId()
                    : conversation.getUserLowId();

            Optional<User> partnerOpt = userRepository.findById(partnerId);
            String partnerUsername = "user_" + partnerId;
            String partnerFullName = "Người dùng #" + partnerId;
            if (partnerOpt.isPresent()) {
                User partner = partnerOpt.get();
                if (partner.getUsername() != null) {
                    partnerUsername = partner.getUsername();
                }
                if (partner.getFullName() != null) {
                    partnerFullName = partner.getFullName();
                }
            }

            List<ChatMessage> latest = chatMessageRepository
                    .findFirst10ByConversationIdOrderBySentAtDescMessageIdDesc(conversation.getConversationId());

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("conversationId", String.valueOf(conversation.getConversationId()));
            item.put("otherUserId", partnerId);
            item.put("otherUsername", partnerUsername);
            item.put("otherFullName", partnerFullName);
            item.put("topic", conversation.getTopic());
            item.put("lastMessage", latest.isEmpty() ? null : latest.get(0).getContent());
            item.put("lastSentAt", latest.isEmpty() ? conversation.getCreatedAt() : latest.get(0).getSentAt());
            conversations.add(item);
        }

        for (Map.Entry<Long, ChatMessage> entry : latestByPartner.entrySet()) {
            Long partnerId = entry.getKey();
            boolean alreadyListed = false;
            for (java.util.Map<String, Object> existing : conversations) {
                if (Objects.equals(existing.get("otherUserId"), partnerId)) {
                    alreadyListed = true;
                    break;
                }
            }
            if (alreadyListed) {
                continue;
            }

            ChatMessage lastMsg = entry.getValue();
            Optional<User> partnerOpt = userRepository.findById(partnerId);
            String partnerUsername = "user_" + partnerId;
            String partnerFullName = "Người dùng #" + partnerId;
            if (partnerOpt.isPresent()) {
                User partner = partnerOpt.get();
                if (partner.getUsername() != null) {
                    partnerUsername = partner.getUsername();
                }
                if (partner.getFullName() != null) {
                    partnerFullName = partner.getFullName();
                }
            }

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("conversationId", String.valueOf(partnerId));
            item.put("otherUserId", partnerId);
            item.put("otherUsername", partnerUsername);
            item.put("otherFullName", partnerFullName);
            item.put("lastMessage", lastMsg.getContent());
            item.put("lastSentAt", lastMsg.getSentAt());
            conversations.add(item);
        }

        return ResponseEntity.ok(conversations);
    }

    /** Chỉ cho phép mở hội thoại khi món đồ đã có yêu cầu trao đổi ở trạng thái ACCEPTED giữa 2 người. */
    @PostMapping("/conversations")
    @Transactional
    public ResponseEntity<?> startConversation(
            @Valid @RequestBody StartConversationRequest request,
            Authentication authentication) {
        try {
            User currentUser = getCurrentUser(authentication);

            Optional<Item> targetItemOpt = itemRepository.findById(request.targetItemId());
            if (targetItemOpt.isEmpty()) {
                throw new IllegalArgumentException("Món đồ không còn tồn tại.");
            }
            Item targetItem = targetItemOpt.get();

            if (targetItem.getUserId() == null || Objects.equals(targetItem.getUserId(), currentUser.getId())) {
                throw new IllegalArgumentException("Bạn không thể bắt đầu hội thoại với món đồ của chính mình.");
            }

            Optional<User> partnerOpt = userRepository.findById(targetItem.getUserId());
            if (partnerOpt.isEmpty()) {
                throw new IllegalArgumentException("Không tìm thấy chủ sở hữu món đồ.");
            }
            User partner = partnerOpt.get();

            List<ExchangeDeal> userDeals = exchangeDealRepository
                    .findByRequesterIdOrReceiverIdOrderByCreatedAtDesc(currentUser.getId(), currentUser.getId());
            ExchangeDeal acceptedDeal = null;
            for (ExchangeDeal deal : userDeals) {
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

            Map<String, Object> response = new LinkedHashMap<>();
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

    /** Lấy lịch sử tin nhắn; chỉ cho phép người tham gia hội thoại truy cập. */
    @GetMapping("/conversations/{conversationId}/messages")
    public ResponseEntity<?> getMessages(
            @PathVariable String conversationId,
            Authentication authentication) {
        try {
            User currentUser = getCurrentUser(authentication);
            Long requestedConversationId = Long.valueOf(conversationId.trim());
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

    /** Gửi tin nhắn trong hội thoại đã xác thực; bắt buộc gắn với 1 Deal đang ACCEPTED. */
    @PostMapping("/conversations/{conversationId}/messages")
    @Transactional
    public ResponseEntity<?> sendConversationMessage(
            @PathVariable Long conversationId,
            @Valid @RequestBody SendMessageRequest request,
            Authentication authentication) {
        try {
            User sender = getCurrentUser(authentication);
            Optional<Conversation> conversationOpt = conversationRepository
                    .findParticipantConversation(conversationId, sender.getId());
            if (conversationOpt.isEmpty()) {
                throw new IllegalArgumentException(
                        "Không tìm thấy hội thoại hoặc bạn không có quyền truy cập.");
            }
            Conversation conversation = conversationOpt.get();

            Long receiverId = conversation.getUserLowId().equals(sender.getId())
                    ? conversation.getUserHighId()
                    : conversation.getUserLowId();
            Optional<User> receiverOpt = userRepository.findById(receiverId);
            if (receiverOpt.isEmpty()) {
                throw new IllegalArgumentException("Không tìm thấy người nhận.");
            }
            User receiver = receiverOpt.get();

            ExchangeDeal deal = validateAcceptedDeal(sender.getId(), receiverId, request.getDealId());

            ChatMessage message = createMessage(sender.getId(), receiverId, conversationId, deal.getDealId(), request);
            ChatMessage saved = chatMessageRepository.save(message);
            notificationService.createNewMessageNotification(
                    receiver, sender, conversation, saved.getContent());
            return ResponseEntity.ok(ApiResponse.success(saved, "Gửi tin nhắn thành công"));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(403, ex.getMessage(), null));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, ex.getMessage(), null));
        }
    }

    /** Gửi tin nhắn trực tiếp; cũng bắt buộc có Deal đang ACCEPTED giữa hai người. */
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

            Optional<User> receiverOpt = userRepository.findById(receiverId);
            if (receiverOpt.isEmpty()) {
                throw new IllegalArgumentException("Người nhận không tồn tại");
            }
            User receiver = receiverOpt.get();

            ExchangeDeal deal = validateAcceptedDeal(sender.getId(), receiverId, request.getDealId());

            Conversation conversation = getOrCreateConversation(sender, receiver, null);
            ChatMessage saved = chatMessageRepository.save(
                    createMessage(sender.getId(), receiverId, conversation.getConversationId(), deal.getDealId(), request));
            notificationService.createNewMessageNotification(
                    receiver, sender, conversation, saved.getContent());
            return ResponseEntity.ok(ApiResponse.success(saved, "Gửi tin nhắn thành công"));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(403, ex.getMessage(), null));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(400, ex.getMessage(), null));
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

        Optional<Conversation> existingOpt = conversationRepository
                .findByUserLowIdAndUserHighId(userLowId, userHighId);
        Conversation conversation;
        if (existingOpt.isPresent()) {
            conversation = existingOpt.get();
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
        ChatMessage message = new ChatMessage();
        message.setSenderId(senderId);
        message.setReceiverId(receiverId);
        message.setConversationId(conversationId);
        message.setDealId(dealId);
        message.setMessageType("TEXT");
        message.setContent(request.getContent().trim());
        message.setIsRead(false);
        message.setSentAt(LocalDateTime.now());
        return message;
    }
}