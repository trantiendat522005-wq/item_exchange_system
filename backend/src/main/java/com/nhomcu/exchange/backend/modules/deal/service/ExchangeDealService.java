package com.nhomcu.exchange.backend.modules.deal.service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.nhomcu.exchange.backend.modules.chat.model.ChatMessage;
import com.nhomcu.exchange.backend.modules.chat.model.Conversation;
import com.nhomcu.exchange.backend.modules.chat.repository.ChatMessageRepository;
import com.nhomcu.exchange.backend.modules.chat.repository.ConversationRepository;
import com.nhomcu.exchange.backend.modules.deal.dto.CreateDealRequest;
import com.nhomcu.exchange.backend.modules.deal.dto.DealResponse;
import com.nhomcu.exchange.backend.modules.deal.model.ExchangeDeal;
import com.nhomcu.exchange.backend.modules.deal.model.ExchangeOfferItem;
import com.nhomcu.exchange.backend.modules.deal.repository.ExchangeDealRepository;
import com.nhomcu.exchange.backend.modules.deal.repository.ExchangeOfferItemRepository;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;
import com.nhomcu.exchange.backend.modules.matching.service.MatchingPolicy;
import com.nhomcu.exchange.backend.modules.notification.model.Notification;
import com.nhomcu.exchange.backend.modules.notification.repository.NotificationRepository;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;

@Service
public class ExchangeDealService {

    private static final Logger logger = LoggerFactory.getLogger(ExchangeDealService.class);

    private final ExchangeDealRepository dealRepository;
    private final ExchangeOfferItemRepository offerItemRepository;
    private final NotificationRepository notificationRepository;
    private final ItemRepository itemRepository;
    private final UserRepository userRepository;
    private final ConversationRepository conversationRepository;
    private final ChatMessageRepository messageRepository;
    private final MatchingPolicy matchingPolicy;
    private final SimpMessagingTemplate messagingTemplate;

    public ExchangeDealService(
            ExchangeDealRepository dealRepository,
            ExchangeOfferItemRepository offerItemRepository,
            NotificationRepository notificationRepository,
            ItemRepository itemRepository,
            UserRepository userRepository,
            ConversationRepository conversationRepository,
            ChatMessageRepository messageRepository,
            MatchingPolicy matchingPolicy,
            SimpMessagingTemplate messagingTemplate) {
        this.dealRepository = dealRepository;
        this.offerItemRepository = offerItemRepository;
        this.notificationRepository = notificationRepository;
        this.itemRepository = itemRepository;
        this.userRepository = userRepository;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.matchingPolicy = matchingPolicy;
        this.messagingTemplate = messagingTemplate;
    }

    /** Lấy danh sách trao đổi gửi đi hoặc nhận về của người dùng. */
    @Transactional(readOnly = true)
    public List<DealResponse> findForUser(String username) {
        User user = currentUser(username);
        return dealRepository.findByRequesterIdOrReceiverIdOrderByCreatedAtDesc(user.getId(), user.getId())
                .stream()
                .map(deal -> toResponse(deal, user))
                .toList();
    }

    /** Tạo yêu cầu trao đổi sau khi kiểm tra quyền sở hữu và điều kiện hai chiều. */
    @Transactional
    public DealResponse create(String username, CreateDealRequest request) {
        User requester = currentUser(username);
        Item offered = ownedAvailableItem(requester.getId(), request.offeredItemId());
        Item target = itemRepository.findById(request.requestedItemId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy món đồ được yêu cầu."));
        if (target.getUserId() == null || Objects.equals(target.getUserId(), requester.getId())) {
            throw new IllegalArgumentException("Bạn không thể gửi yêu cầu cho món đồ của chính mình.");
        }
        if (!available(target) || !mutuallyCompatible(offered, target)) {
            throw new IllegalArgumentException(
                    "Hai món đồ chưa đáp ứng điều kiện trao đổi hai chiều hoặc không còn khả dụng.");
        }
        if (dealRepository.findFirstByRequesterIdAndTargetItemIdAndStatus(
                requester.getId(), target.getItemId(), "PENDING").isPresent()) {
            throw new IllegalArgumentException("Bạn đã gửi yêu cầu trao đổi món này và đang chờ phản hồi.");
        }

        ExchangeDeal deal = new ExchangeDeal();
        deal.setRequesterId(requester.getId());
        deal.setReceiverId(target.getUserId());
        deal.setTargetItemId(target.getItemId());
        deal.setStatus("PENDING");
        deal.setNote(request.note());
        deal.setCreatedAt(LocalDateTime.now());
        deal.setUpdatedAt(deal.getCreatedAt());
        ExchangeDeal saved = dealRepository.save(deal);
        offerItemRepository.save(new ExchangeOfferItem(saved.getDealId(), offered.getItemId()));

        User receiver = userRepository.findById(target.getUserId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy chủ sở hữu món đồ."));
        String content = requester.getUsername() + " muốn đổi món "
                + offered.getTitle() + " lấy món " + target.getTitle() + ".";
        createNotification(receiver.getId(), "Yêu cầu trao đổi mới", content, "DEAL_REQUEST", saved.getDealId());
        sendEventAfterCommit(receiver.getUsername(),
                event("DEAL_REQUEST", saved, requester.getId(), null, offered, target));
        return toResponse(saved, requester);
    }

    /** Chấp nhận yêu cầu, khóa hai món sang trạng thái đang trao đổi và chèn mốc giao dịch vào khung chat chung. */
    @Transactional
    public DealResponse accept(String username, Long dealId) {
        User receiver = currentUser(username);
        ExchangeDeal deal = pendingDeal(dealId);
        if (!Objects.equals(deal.getReceiverId(), receiver.getId())) {
            throw new IllegalArgumentException("Chỉ người nhận yêu cầu mới có thể chấp nhận.");
        }
        Item offered = offeredItem(deal);
        Item target = itemRepository.findById(deal.getTargetItemId())
                .orElseThrow(() -> new IllegalArgumentException("Món đồ được yêu cầu không còn tồn tại."));
        if (!available(offered) || !available(target) || !mutuallyCompatible(offered, target)) {
            throw new IllegalArgumentException("Một trong hai món không còn khả dụng hoặc tiêu chí đã thay đổi.");
        }

        Long lowUserId = Math.min(deal.getRequesterId(), deal.getReceiverId());
        Long highUserId = Math.max(deal.getRequesterId(), deal.getReceiverId());
        Conversation conversation = conversationRepository.findByUserLowIdAndUserHighId(lowUserId, highUserId)
                .orElseGet(() -> {
                    Conversation created = new Conversation();
                    created.setUserLowId(lowUserId);
                    created.setUserHighId(highUserId);
                    return conversationRepository.save(created);
                });

        offered.setStatus("TRADING");
        target.setStatus("TRADING");
        itemRepository.save(offered);
        itemRepository.save(target);
        deal.setStatus("ACCEPTED");
        deal.setUpdatedAt(LocalDateTime.now());
        ExchangeDeal saved = dealRepository.save(deal);

        // Chèn tin nhắn mốc hệ thống để phân tách Deal mới ngay trên 1 khung chat duy nhất
        ChatMessage dealEvent = new ChatMessage();
        dealEvent.setConversationId(conversation.getConversationId());
        dealEvent.setSenderId(receiver.getId());
        dealEvent.setReceiverId(deal.getRequesterId());
        dealEvent.setDealId(saved.getDealId());
        dealEvent.setMessageType("DEAL_EVENT");
        dealEvent.setContent("Đã chấp nhận trao đổi #" + saved.getDealId() + ": "
                + offered.getTitle() + " ↔ " + target.getTitle());
        ChatMessage savedEvent = messageRepository.save(dealEvent);

        User requester = userRepository.findById(deal.getRequesterId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người gửi yêu cầu."));
        createNotification(requester.getId(), "Yêu cầu trao đổi đã được chấp nhận",
                receiver.getUsername() + " đã đồng ý đổi " + offered.getTitle()
                        + " lấy " + target.getTitle() + ".",
                "DEAL_ACCEPTED", saved.getDealId());

        sendEventAfterCommit(requester.getUsername(),
                event("DEAL_ACCEPTED", saved, receiver.getId(), conversation.getConversationId(), offered, target));
        sendConversationEventAfterCommit(
                List.of(requester.getUsername(), receiver.getUsername()),
                conversation.getConversationId(),
                savedEvent);
        return toResponse(saved, receiver);
    }

    /** Từ chối yêu cầu và thông báo kết quả cho người gửi. */
    @Transactional
    public DealResponse reject(String username, Long dealId) {
        User receiver = currentUser(username);
        ExchangeDeal deal = pendingDeal(dealId);
        if (!Objects.equals(deal.getReceiverId(), receiver.getId())) {
            throw new IllegalArgumentException("Chỉ người nhận yêu cầu mới có thể từ chối.");
        }

        deal.setStatus("REJECTED");
        deal.setUpdatedAt(LocalDateTime.now());
        ExchangeDeal saved = dealRepository.save(deal);
        Item offered = offeredItem(deal);
        Item target = itemRepository.findById(deal.getTargetItemId()).orElse(null);
        User requester = userRepository.findById(deal.getRequesterId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người gửi yêu cầu."));
        createNotification(requester.getId(), "Yêu cầu trao đổi đã bị từ chối",
                receiver.getUsername() + " đã từ chối yêu cầu trao đổi của bạn.",
                "DEAL_REJECTED", saved.getDealId());
        sendEventAfterCommit(requester.getUsername(),
                event("DEAL_REJECTED", saved, receiver.getId(), null, offered, target));
        return toResponse(saved, receiver);
    }

    private ExchangeDeal pendingDeal(Long dealId) {
        ExchangeDeal deal = dealRepository.findById(dealId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu trao đổi."));
        if (!"PENDING".equalsIgnoreCase(deal.getStatus())) {
            throw new IllegalArgumentException("Yêu cầu này không còn chờ xử lý.");
        }
        return deal;
    }

    private Item offeredItem(ExchangeDeal deal) {
        ExchangeOfferItem offer = offerItemRepository.findFirstByDealId(deal.getDealId())
                .orElseThrow(() -> new IllegalArgumentException("Yêu cầu không có món đồ đề nghị."));
        return itemRepository.findById(offer.getOfferedItemId())
                .orElseThrow(() -> new IllegalArgumentException("Món đồ đề nghị không còn tồn tại."));
    }

    private Item ownedAvailableItem(Long userId, Long itemId) {
        Item item = itemRepository.findById(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy món đồ đề nghị."));
        if (!Objects.equals(item.getUserId(), userId)) {
            throw new IllegalArgumentException("Món đồ đề nghị không thuộc tài khoản của bạn.");
        }
        if (!available(item)) {
            throw new IllegalArgumentException("Món đồ đề nghị không còn khả dụng.");
        }
        return item;
    }

    private boolean mutuallyCompatible(Item offered, Item target) {
        MatchingPolicy.MatchingContext matchingContext = matchingPolicy.createContext(itemRepository.findAll());
        return matchingPolicy.wants(offered, target, matchingContext)
                && matchingPolicy.wants(target, offered, matchingContext)
                && matchingPolicy.tradeMethodsCompatibleForExchange(
                        offered.getTradeMethod(), target.getTradeMethod());
    }

    private boolean available(Item item) {
        return item != null && "AVAILABLE".equalsIgnoreCase(item.getStatus());
    }

    private boolean allowsChat(ExchangeDeal deal) {
        return deal != null && ("ACCEPTED".equalsIgnoreCase(deal.getStatus())
                || "COMPLETED".equalsIgnoreCase(deal.getStatus()));
    }

    private DealResponse toResponse(ExchangeDeal deal, User currentUser) {
        Item offered = offerItemRepository.findFirstByDealId(deal.getDealId())
                .map(offer -> itemRepository.findById(offer.getOfferedItemId()).orElse(null))
                .orElse(null);
        Item target = itemRepository.findById(deal.getTargetItemId()).orElse(null);
        User requester = userRepository.findById(deal.getRequesterId()).orElse(null);
        User receiver = userRepository.findById(deal.getReceiverId()).orElse(null);

        // Chỉ mở conversationId khi Deal đã được chấp nhận (tránh lộ khung chat cũ cho Deal PENDING)
        Long conversationId = allowsChat(deal)
                ? conversationRepository.findByUserLowIdAndUserHighId(
                        Math.min(deal.getRequesterId(), deal.getReceiverId()),
                        Math.max(deal.getRequesterId(), deal.getReceiverId()))
                        .map(Conversation::getConversationId)
                        .orElse(null)
                : null;

        return new DealResponse(
                deal.getDealId(),
                deal.getStatus(),
                deal.getRequesterId(),
                requester == null ? null : requester.getUsername(),
                requester == null ? null : requester.getFullName(),
                deal.getReceiverId(),
                receiver == null ? null : receiver.getUsername(),
                receiver == null ? null : receiver.getFullName(),
                offered == null ? null : offered.getItemId(),
                offered == null ? "Món đồ không còn tồn tại" : offered.getTitle(),
                target == null ? null : target.getItemId(),
                target == null ? "Món đồ không còn tồn tại" : target.getTitle(),
                conversationId,
                Objects.equals(deal.getRequesterId(), currentUser.getId()),
                deal.getCreatedAt());
    }

    private void createNotification(Long userId, String title, String content, String type, Long dealId) {
        Notification notification = new Notification();
        notification.setUserId(userId);
        notification.setTitle(title);
        notification.setContent(content);
        notification.setType(type);
        notification.setReferenceId(dealId);
        notification.setIsRead(false);
        notification.setCreatedAt(LocalDateTime.now());
        notificationRepository.save(notification);
    }

    private void sendEventAfterCommit(String username, Map<String, Object> payload) {
        Runnable send = () -> {
            try {
                messagingTemplate.convertAndSendToUser(username, "/queue/matches", payload);
            } catch (MessageDeliveryException exception) {
                logger.error("Deal was committed, but its WebSocket event could not be delivered.", exception);
            }
        };
        runAfterCommit(send);
    }

    private void sendConversationEventAfterCommit(List<String> usernames, Long conversationId, ChatMessage savedEvent) {
        Runnable send = () -> {
            for (String targetUsername : usernames) {
                try {
                    messagingTemplate.convertAndSendToUser(
                            targetUsername,
                            "/queue/conversations/" + conversationId,
                            savedEvent);
                } catch (MessageDeliveryException exception) {
                    logger.error("Deal event message saved, but WebSocket broadcast failed.", exception);
                }
            }
        };
        runAfterCommit(send);
    }

    private void runAfterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    private Map<String, Object> event(
            String type, ExchangeDeal deal, Long partnerId, Long conversationId, Item offered, Item target) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", type);
        event.put("dealId", deal.getDealId());
        event.put("partnerId", partnerId);
        userRepository.findById(partnerId).ifPresent(partner -> {
            event.put("partnerUsername", partner.getUsername());
            event.put("partnerName", partner.getFullName());
        });
        event.put("conversationId", conversationId);
        event.put("offeredItemId", offered == null ? null : offered.getItemId());
        event.put("offeredItemTitle", offered == null ? null : offered.getTitle());
        event.put("targetItemId", target == null ? null : target.getItemId());
        event.put("targetItemTitle", target == null ? null : target.getTitle());
        return event;
    }

    private User currentUser(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản hiện tại."));
    }
}