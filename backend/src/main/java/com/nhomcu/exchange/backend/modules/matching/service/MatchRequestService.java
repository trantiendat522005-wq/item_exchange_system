package com.nhomcu.exchange.backend.modules.matching.service;

import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nhomcu.exchange.backend.modules.chat.model.Conversation;
import com.nhomcu.exchange.backend.modules.chat.repository.ConversationRepository;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.repository.ItemImageRepository;
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;
import com.nhomcu.exchange.backend.modules.matching.dto.CreateMatchRequest;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchCandidateResponse;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchRequestResponse;
import com.nhomcu.exchange.backend.modules.matching.model.MatchRequestStatus;
import com.nhomcu.exchange.backend.modules.matching.model.PersistentMatchRequest;
import com.nhomcu.exchange.backend.modules.matching.repository.PersistentMatchRequestRepository;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;

@Service
public class MatchRequestService {
    private final ItemRepository itemRepository;
    private final ItemImageRepository itemImageRepository;
    private final UserRepository userRepository;
    private final PersistentMatchRequestRepository matchRequestRepository;
    private final ConversationRepository conversationRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final MatchingPolicy matchingPolicy;

    public MatchRequestService(
            ItemRepository itemRepository,
            ItemImageRepository itemImageRepository,
            UserRepository userRepository,
            PersistentMatchRequestRepository matchRequestRepository,
            ConversationRepository conversationRepository,
            SimpMessagingTemplate messagingTemplate,
            MatchingPolicy matchingPolicy) {
        this.itemRepository = itemRepository;
        this.itemImageRepository = itemImageRepository;
        this.userRepository = userRepository;
        this.matchRequestRepository = matchRequestRepository;
        this.conversationRepository = conversationRepository;
        this.messagingTemplate = messagingTemplate;
        this.matchingPolicy = matchingPolicy;
    }

    /** Tạo danh sách gợi ý dựa trên quyền sở hữu và tính tương thích hai chiều. */
    @Transactional(readOnly = true)
    public List<MatchCandidateResponse> suggestions(String username, Long offeredItemId) {
        User user = currentUser(username);
        Item offered = ownedAvailableItem(user.getId(), offeredItemId);
        List<Item> allItems = itemRepository.findAll();
        MatchingPolicy.MatchingContext matchingContext = matchingPolicy.createContext(allItems);
        return allItems.stream()
                .filter(item -> !Objects.equals(item.getItemId(), offered.getItemId()))
                .filter(item -> item.getUserId() != null && !item.getUserId().equals(user.getId()))
                .filter(item -> available(item) && mutuallyCompatible(offered, item, matchingContext))
                .map(item -> candidate(item, offered, matchingContext))
                .toList();
    }

    /** Lưu yêu cầu matching và phát thông tin cho chủ món đồ được yêu cầu. */
    @Transactional
    public PersistentMatchRequest create(String username, CreateMatchRequest request) {
        User requester = currentUser(username);
        Item offered = ownedAvailableItem(requester.getId(), request.offeredItemId());
        Item requested = itemRepository.findById(request.requestedItemId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy món đồ được yêu cầu."));
        MatchingPolicy.MatchingContext matchingContext = matchingPolicy.createContext(itemRepository.findAll());
        if (requested.getUserId() == null || requested.getUserId().equals(requester.getId())) {
            throw new IllegalArgumentException("Bạn không thể gửi yêu cầu cho món đồ của chính mình.");
        }
        if (!available(requested) || !mutuallyCompatible(offered, requested, matchingContext)) {
            throw new IllegalArgumentException("Hai món đồ không còn khả dụng hoặc không đáp ứng điều kiện trao đổi hai chiều.");
        }
        String pairKey = pairKey(offered.getItemId(), requested.getItemId());
        if (matchRequestRepository.findByPairKey(pairKey).isPresent()) {
            throw new IllegalArgumentException("Yêu cầu cho cặp món đồ này đã tồn tại.");
        }

        PersistentMatchRequest match = new PersistentMatchRequest();
        match.setRequesterUserId(requester.getId());
        match.setOfferedItemId(offered.getItemId());
        match.setRequestedItemId(requested.getItemId());
        match.setPairKey(pairKey);
        try {
            PersistentMatchRequest saved = matchRequestRepository.save(match);
            userRepository.findById(requested.getUserId()).ifPresent(recipient ->
                    messagingTemplate.convertAndSendToUser(recipient.getUsername(), "/queue/matches", saved));
            return saved;
        } catch (DataIntegrityViolationException ex) {
            throw new IllegalArgumentException("Yêu cầu cho cặp món đồ này đã tồn tại.");
        }
    }

    /** Tổng hợp yêu cầu gửi đi và nhận về để hiển thị theo thời gian mới nhất. */
    @Transactional(readOnly = true)
    public List<MatchRequestResponse> requests(String username) {
        User user = currentUser(username);
        var ownedIds = itemRepository.findByUserId(user.getId()).stream()
                .map(Item::getItemId)
                .toList();
        return matchRequestRepository.findAll().stream()
                .filter(match -> Objects.equals(match.getRequesterUserId(), user.getId())
                        || ownedIds.contains(match.getOfferedItemId())
                        || ownedIds.contains(match.getRequestedItemId()))
                .sorted(Comparator.comparing(PersistentMatchRequest::getCreatedAt).reversed())
                .map(match -> requestResponse(match, user))
                .toList();
    }

    private MatchRequestResponse requestResponse(PersistentMatchRequest match, User currentUser) {
        Item offered = itemRepository.findById(match.getOfferedItemId()).orElse(null);
        Item target = itemRepository.findById(match.getRequestedItemId()).orElse(null);
        Long otherUserId = Objects.equals(match.getRequesterUserId(), currentUser.getId())
                ? (target == null ? null : target.getUserId())
                : (offered == null ? null : offered.getUserId());
        String otherUsername = otherUserId == null
                ? "thành viên"
                : userRepository.findById(otherUserId).map(User::getUsername).orElse("thành viên");
        return new MatchRequestResponse(
                match.getMatchId(),
                match.getStatus(),
                Objects.equals(match.getRequesterUserId(), currentUser.getId()),
                otherUsername,
                offered == null ? null : new MatchRequestResponse.MatchItemSummary(offered.getItemId(), offered.getTitle()),
                target == null ? null : new MatchRequestResponse.MatchItemSummary(target.getItemId(), target.getTitle()),
                match.getConversationId());
    }

    /** Chấp nhận một yêu cầu, đánh dấu hai món đang giao dịch và tạo hội thoại. */
    @Transactional
    public PersistentMatchRequest accept(String username, Long matchId) {
        User user = currentUser(username);
        PersistentMatchRequest match = pending(matchId);
        Item offered = itemRepository.findById(match.getOfferedItemId())
                .orElseThrow(() -> new IllegalArgumentException("Món đồ đề nghị không còn tồn tại."));
        Item requested = itemRepository.findById(match.getRequestedItemId())
                .orElseThrow(() -> new IllegalArgumentException("Món đồ được yêu cầu không còn tồn tại."));
        if (!user.getId().equals(requested.getUserId())) {
            throw new IllegalArgumentException("Chỉ chủ sở hữu món đồ được yêu cầu mới có thể chấp nhận.");
        }
        MatchingPolicy.MatchingContext matchingContext = matchingPolicy.createContext(itemRepository.findAll());
        if (!available(offered) || !available(requested)
                || !mutuallyCompatible(offered, requested, matchingContext)) {
            throw new IllegalArgumentException("Một trong hai món đồ không còn khả dụng hoặc điều kiện trao đổi đã thay đổi.");
        }

        Long lowId = Math.min(offered.getUserId(), requested.getUserId());
        Long highId = Math.max(offered.getUserId(), requested.getUserId());
        Conversation conversation = conversationRepository.findByUserLowIdAndUserHighId(lowId, highId)
                .orElseGet(() -> {
                    Conversation created = new Conversation();
                    created.setUserLowId(lowId);
                    created.setUserHighId(highId);
                    return conversationRepository.save(created);
                });
        offered.setStatus("TRADING");
        requested.setStatus("TRADING");
        itemRepository.save(offered);
        itemRepository.save(requested);
        for (PersistentMatchRequest pending : matchRequestRepository.findAll()) {
            boolean overlaps = Objects.equals(pending.getOfferedItemId(), offered.getItemId())
                    || Objects.equals(pending.getRequestedItemId(), offered.getItemId())
                    || Objects.equals(pending.getOfferedItemId(), requested.getItemId())
                    || Objects.equals(pending.getRequestedItemId(), requested.getItemId());
            if (!Objects.equals(pending.getMatchId(), match.getMatchId())
                    && pending.getStatus() == MatchRequestStatus.PENDING && overlaps) {
                pending.setStatus(MatchRequestStatus.REJECTED);
                pending.setUpdatedAt(LocalDateTime.now());
                matchRequestRepository.save(pending);
            }
        }
        match.setConversationId(conversation.getConversationId());
        match.setStatus(MatchRequestStatus.MATCHED);
        match.setUpdatedAt(LocalDateTime.now());
        PersistentMatchRequest saved = matchRequestRepository.save(match);
        publishMatchEvent(offered.getUserId(), saved);
        publishMatchEvent(requested.getUserId(), saved);
        return saved;
    }

    @Transactional
    public PersistentMatchRequest reject(String username, Long matchId) {
        User user = currentUser(username);
        PersistentMatchRequest match = pending(matchId);
        Item requested = itemRepository.findById(match.getRequestedItemId())
                .orElseThrow(() -> new IllegalArgumentException("Món đồ được yêu cầu không còn tồn tại."));
        if (!user.getId().equals(requested.getUserId())) {
            throw new IllegalArgumentException("Chỉ chủ sở hữu món đồ được yêu cầu mới có thể từ chối.");
        }
        match.setStatus(MatchRequestStatus.REJECTED);
        match.setUpdatedAt(LocalDateTime.now());
        PersistentMatchRequest saved = matchRequestRepository.save(match);
        userRepository.findById(match.getRequesterUserId()).ifPresent(requester ->
                messagingTemplate.convertAndSendToUser(requester.getUsername(), "/queue/matches", saved));
        return saved;
    }

    private void publishMatchEvent(Long userId, PersistentMatchRequest match) {
        userRepository.findById(userId).ifPresent(user ->
                messagingTemplate.convertAndSendToUser(user.getUsername(), "/queue/matches", match));
    }

    private PersistentMatchRequest pending(Long id) {
        PersistentMatchRequest match = matchRequestRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu matching."));
        if (match.getStatus() != MatchRequestStatus.PENDING) {
            throw new IllegalArgumentException("Yêu cầu này không còn ở trạng thái chờ xử lý.");
        }
        return match;
    }

    private User currentUser(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản hiện tại."));
    }

    private Item ownedAvailableItem(Long userId, Long itemId) {
        Item item = itemRepository.findById(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy món đồ đề nghị."));
        if (!userId.equals(item.getUserId())) {
            throw new IllegalArgumentException("Món đồ đề nghị không thuộc tài khoản của bạn.");
        }
        if (!available(item)) {
            throw new IllegalArgumentException("Món đồ đề nghị không còn khả dụng.");
        }
        return item;
    }

    private boolean available(Item item) {
        return item != null && "AVAILABLE".equalsIgnoreCase(item.getStatus());
    }

    private boolean mutuallyCompatible(
            Item offered,
            Item requested,
            MatchingPolicy.MatchingContext matchingContext) {
        return available(offered) && available(requested)
                && matchingPolicy.tradeMethodsCompatibleForExchange(
                        offered.getTradeMethod(), requested.getTradeMethod())
                && matchingPolicy.wants(offered, requested, matchingContext)
                && matchingPolicy.wants(requested, offered, matchingContext);
    }

    private MatchCandidateResponse candidate(
            Item item,
            Item offered,
            MatchingPolicy.MatchingContext matchingContext) {
        User owner = userRepository.findById(item.getUserId()).orElse(null);
        return new MatchCandidateResponse(
                item.getItemId(), item.getUserId(),
                owner == null ? "user_" + item.getUserId() : owner.getUsername(),
                owner == null ? null : owner.getFullName(), item.getTitle(), item.getCategoryId(),
                itemImageRepository.findFirstByItemIdOrderByThumbnailDescDisplayOrderAsc(item.getItemId())
                        .map(image -> image.getImageUrl()).orElse(null),
                item.getDescription(), item.getExchangePreference(), item.getEstimatedValue(),
                item.getConditionStatus(), item.getTradeMethod(), item.getDistrict(), item.getCity(),
                matchingPolicy.wants(offered, item, matchingContext),
                matchingPolicy.wants(item, offered, matchingContext),
                matchingPolicy.wants(offered, item, matchingContext),
                mutuallyCompatible(offered, item, matchingContext));
    }

    private String pairKey(Long first, Long second) {
        return Math.min(first, second) + ":" + Math.max(first, second);
    }

    private String normalize(String value) {
        String normalized = value == null ? "" : value.trim().toLowerCase(Locale.ROOT).replace('đ', 'd');
        return Normalizer.normalize(normalized, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replaceAll("\\s+", " ");
    }
}
