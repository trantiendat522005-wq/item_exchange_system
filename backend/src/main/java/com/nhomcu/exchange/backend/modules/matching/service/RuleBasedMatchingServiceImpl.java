package com.nhomcu.exchange.backend.modules.matching.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.repository.ItemImageRepository;
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;
import com.nhomcu.exchange.backend.modules.item.service.ItemService;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchCandidateResponse;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchResultResponse;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchSwipeRequest;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchingQueryRequest;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchingRequest;
import com.nhomcu.exchange.backend.modules.matching.model.MatchSwipe;
import com.nhomcu.exchange.backend.modules.matching.repository.MatchSwipeRepository;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;


@Service
@Primary
public class RuleBasedMatchingServiceImpl implements IMatchingService {

    private final ItemRepository itemRepository;
    private final ItemImageRepository itemImageRepository;
    private final UserRepository userRepository;
    private final MatchSwipeRepository matchSwipeRepository;
    private final MatchingPolicy matchingPolicy;
    private final ItemService itemService;

    public RuleBasedMatchingServiceImpl(
            ItemRepository itemRepository,
            ItemImageRepository itemImageRepository,
            UserRepository userRepository,
            MatchSwipeRepository matchSwipeRepository,
            MatchingPolicy matchingPolicy,
            ItemService itemService
    ) {
        this.itemRepository = itemRepository;
        this.itemImageRepository = itemImageRepository;
        this.userRepository = userRepository;
        this.matchSwipeRepository = matchSwipeRepository;
        this.matchingPolicy = matchingPolicy;
        this.itemService = itemService;
    }

    /** Tìm món theo bộ lọc cơ bản: danh mục, khu vực, tình trạng và giá. */
    @Override
    public List<Item> findMatchedItems(Long currentUserId, MatchingRequest request) {
        List allItems = itemRepository.findAll();
     List matched = new ArrayList();

     for (int i = 0; i < allItems.size(); i++) {
         Item item = (Item) allItems.get(i);
         if (item.getUserId() == null || item.getUserId().equals(currentUserId)) {
             continue;
         }
         if (!"AVAILABLE".equalsIgnoreCase(item.getStatus())) {
             continue;
         }
         if (request.getCategoryId() != null && !request.getCategoryId().equals(item.getCategoryId())) {
             continue;
         }
         if (request.getCity() != null && !request.getCity().equalsIgnoreCase(item.getCity())) {
             continue;
         }
         if (request.getDistrict() != null && !request.getDistrict().equalsIgnoreCase(item.getDistrict())) {
             continue;
         }
         if (request.getConditionStatus() != null
                 && !request.getConditionStatus().equalsIgnoreCase(item.getConditionStatus())) {
             continue;
         }

         BigDecimal value = item.getEstimatedValue() != null
                 ? item.getEstimatedValue()
                 : BigDecimal.ZERO;
         if (request.getMinEstimatedValue() != null
                 && value.compareTo(request.getMinEstimatedValue()) < 0) {
             continue;
         }
         if (request.getMaxEstimatedValue() != null
                 && value.compareTo(request.getMaxEstimatedValue()) > 0) {
             continue;
         }

         if (request.getTradeMethod() != null
                 && !request.getTradeMethod().equalsIgnoreCase(item.getTradeMethod())
                 && !"BOTH".equalsIgnoreCase(item.getTradeMethod())) {
             continue;
         }

         matched.add(itemService.maskPublicLocation(item));
     }

     return matched;
    }

    /** Lọc và xếp hạng ứng viên dựa trên món đổi, nhu cầu và vị trí. */
    @Override
    @Transactional(readOnly = true)
    public List<MatchCandidateResponse> findCandidates(String currentUsername, MatchingQueryRequest query) {
        User currentUser = getCurrentUser(currentUsername);
        Item myOffer = query.myOfferItemId() == null
                ? null
                : getOwnedItem(currentUser.getId(), query.myOfferItemId());
        ensureAvailableOffer(myOffer);
        List<Item> allItems = itemRepository.findAll();
        List<Item> matchingCorpus = new ArrayList<>(allItems);
        if (myOffer != null && matchingCorpus.stream()
                .noneMatch(item -> Objects.equals(item.getItemId(), myOffer.getItemId()))) {
            matchingCorpus.add(myOffer);
        }
        MatchingPolicy.MatchingContext matchingContext = matchingPolicy.createContext(matchingCorpus);

        String myWanted = Optional.ofNullable(query.wantedItemKeyword()).orElse("").trim();

        return allItems.stream()
                .filter(candidate -> candidate.getUserId() != null
                        && !candidate.getUserId().equals(currentUser.getId()))
                .filter(candidate -> "AVAILABLE".equalsIgnoreCase(candidate.getStatus()))
                .filter(candidate -> myOffer == null || !candidate.getItemId().equals(myOffer.getItemId()))
                .filter(candidate -> matchesLocation(candidate, query))
                .filter(candidate -> isRelevant(candidate, myWanted, myOffer, matchingContext))
                .sorted((first, second) -> Double.compare(
                        candidateRank(second, currentUser, myWanted, myOffer, query, matchingContext),
                        candidateRank(first, currentUser, myWanted, myOffer, query, matchingContext)))
                .map(candidate -> toCandidate(candidate, myWanted, myOffer, matchingContext))
                .toList();
    }

    /** Ghi nhận lượt thích/bỏ qua và xác định khi hai bên tạo match hai chiều. */
    @Override
    @Transactional
    public MatchResultResponse swipe(String currentUsername, MatchSwipeRequest request) {
        User currentUser = getCurrentUser(currentUsername);
        Item myOffer = request.myOfferItemId() == null
                ? null
                : getOwnedItem(currentUser.getId(), request.myOfferItemId());
        ensureAvailableOffer(myOffer);

        Item targetItem = itemRepository.findById(request.targetItemId())
                .orElseThrow(() -> new IllegalArgumentException("Món đồ bạn chọn không còn tồn tại."));
        Long partnerId = targetItem.getUserId();
        if (partnerId == null || currentUser.getId().equals(partnerId)) {
            throw new IllegalArgumentException("Bạn không thể matching với món đồ của chính mình.");
        }
        if (!"AVAILABLE".equalsIgnoreCase(targetItem.getStatus())) {
            throw new IllegalArgumentException("Món đồ này không còn khả dụng.");
        }

        String direction = Optional.ofNullable(request.direction())
                .map(value -> value.trim().toUpperCase(Locale.ROOT))
                .filter(value -> !value.isEmpty())
                .orElse("LIKE");
        if ("LIKE".equals(direction) && myOffer == null) {
            throw new IllegalArgumentException("Hãy chọn món bạn muốn đem đổi trước khi gửi lời thích.");
        }
        Long myOfferId = myOffer == null ? null : myOffer.getItemId();

        MatchSwipe swipe = matchSwipeRepository
                .findBySwiperUserIdAndTargetItemId(currentUser.getId(), targetItem.getItemId())
                .orElseGet(MatchSwipe::new);
        swipe.setSwiperUserId(currentUser.getId());
        swipe.setTargetItemId(targetItem.getItemId());
        swipe.setOfferedItemId(myOfferId);
        swipe.setWantedItemKeyword(normalizeKeyword(request.wantedItemKeyword()));
        swipe.setDirection(direction);
        swipe.setUpdatedAt(java.time.LocalDateTime.now());
        matchSwipeRepository.save(swipe);

        boolean matched = "LIKE".equals(direction)
                && myOfferId != null
                && matchSwipeRepository.existsBySwiperUserIdAndTargetItemIdAndOfferedItemIdAndDirection(
                        partnerId,
                        myOfferId,
                        targetItem.getItemId(),
                        "LIKE"
                );
        if (matched) {
            return new MatchResultResponse(
                    true,
                    "MATCHED",
                    myOfferId,
                    request.wantedItemKeyword(),
                    targetItem.getItemId(),
                    partnerId,
                    resolveUsername(partnerId),
                    resolveConversationId(currentUser.getId(), partnerId),
                    "Hai bạn đã cùng thích cặp món này. Bắt đầu trao đổi nhé!"
            );
        }

        boolean liked = "LIKE".equals(direction);
        return new MatchResultResponse(
                false,
                liked ? "LIKED_WAITING" : "PASSED",
                myOfferId,
                request.wantedItemKeyword(),
                targetItem.getItemId(),
                partnerId,
                resolveUsername(partnerId),
                null,
                liked
                        ? "Đã gửi lời thích món đồ! Khi hai bên cùng thích đúng cặp món, hai bạn sẽ thành match."
                        : "Đã bỏ qua món đồ này."
        );
    }

    private MatchCandidateResponse toCandidate(
            Item candidate,
            String myWanted,
            Item myOffer,
            MatchingPolicy.MatchingContext matchingContext) {
        Long ownerId = candidate.getUserId();
        User owner = userRepository.findById(ownerId).orElse(null);

        return new MatchCandidateResponse(
                candidate.getItemId(),
                ownerId,
                owner != null ? owner.getUsername() : "user_" + ownerId,
                owner != null ? owner.getFullName() : null,
                candidate.getTitle(),
                candidate.getCategoryId(),
                itemImageRepository
                        .findFirstByItemIdOrderByThumbnailDescDisplayOrderAsc(candidate.getItemId())
                        .map(image -> image.getImageUrl())
                        .orElse(null),
                candidate.getDescription(),
                candidate.getExchangePreference(),
                candidate.getEstimatedValue(),
                candidate.getConditionStatus(),
                candidate.getTradeMethod(),
                firstNonBlank(candidate.getDistrict(), owner == null ? null : owner.getDistrict()),
                firstNonBlank(candidate.getCity(), owner == null ? null : owner.getCity()),
                !myWanted.isEmpty() && matchingPolicy.keywordMatchesItem(myWanted, candidate, matchingContext),
                myOffer != null && matchingPolicy.wants(candidate, myOffer, matchingContext),
                myOffer != null && matchingPolicy.wants(myOffer, candidate, matchingContext),
                canRequestExchange(myOffer, candidate, matchingContext)
        );
    }

    private boolean canRequestExchange(
            Item myOffer,
            Item candidate,
            MatchingPolicy.MatchingContext matchingContext) {
        return myOffer != null
                && "AVAILABLE".equalsIgnoreCase(myOffer.getStatus())
                && "AVAILABLE".equalsIgnoreCase(candidate.getStatus())
                && matchingPolicy.tradeMethodsCompatibleForExchange(
                        myOffer.getTradeMethod(), candidate.getTradeMethod())
                && matchingPolicy.wants(myOffer, candidate, matchingContext)
                && matchingPolicy.wants(candidate, myOffer, matchingContext);
    }

    private boolean isRelevant(
            Item candidate,
            String myWanted,
            Item myOffer,
            MatchingPolicy.MatchingContext matchingContext) {
        boolean wantedMatches = !myWanted.isEmpty()
                && matchingPolicy.keywordMatchesItem(myWanted, candidate, matchingContext);
        if (myOffer == null) {
            return wantedMatches;
        }

        return canRequestExchange(myOffer, candidate, matchingContext)
                && (myWanted.isEmpty() || wantedMatches);
    }

    private double candidateRank(
            Item candidate,
            User currentUser,
            String myWanted,
            Item myOffer,
            MatchingQueryRequest query,
            MatchingPolicy.MatchingContext matchingContext) {
        double intentScore = 0;
        if (!myWanted.isEmpty()) {
            intentScore = Math.max(intentScore,
                    matchingPolicy.textMatchScore(myWanted, candidate.getTitle() + " "
                            + candidate.getDescription() + " " + candidate.getBrand(), matchingContext));
        }
        if (myOffer != null) {
            intentScore = Math.max(intentScore, matchingPolicy.textMatchScore(
                    candidate.getExchangePreference(),
                    myOffer.getTitle() + " " + myOffer.getDescription() + " " + myOffer.getBrand(),
                    matchingContext));
            if (candidate.getPreferredCategoryId() != null
                    && candidate.getPreferredCategoryId().equals(myOffer.getCategoryId())) {
                intentScore = Math.max(intentScore, 1);
            }
        }

        User owner = userRepository.findById(candidate.getUserId()).orElse(null);
        String city = firstNonBlank(candidate.getCity(), owner == null ? null : owner.getCity());
        String district = firstNonBlank(candidate.getDistrict(), owner == null ? null : owner.getDistrict());
        double locationScore = 0;
        String preferredCity = firstNonBlank(query.city(), currentUser.getCity());
        String preferredDistrict = firstNonBlank(query.district(), currentUser.getDistrict());
        if (hasText(preferredCity) && sameLocation(preferredCity, city)) locationScore += 1;
        if (hasText(preferredDistrict) && sameLocation(preferredDistrict, district)) locationScore += 2;
        return intentScore * 10 + locationScore;
    }

    private boolean matchesLocation(Item candidate, MatchingQueryRequest query) {
        if (!hasText(query.city()) && !hasText(query.district())) return true;
        User owner = userRepository.findById(candidate.getUserId()).orElse(null);
        String city = firstNonBlank(candidate.getCity(), owner == null ? null : owner.getCity());
        String district = firstNonBlank(candidate.getDistrict(), owner == null ? null : owner.getDistrict());
        return (!hasText(query.city()) || sameLocation(query.city(), city))
                && (!hasText(query.district()) || sameLocation(query.district(), district));
    }

    private boolean sameLocation(String first, String second) {
        return matchingPolicy.normalizeLocation(first)
                .equals(matchingPolicy.normalizeLocation(second));
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String firstNonBlank(String preferred, String fallback) {
        return hasText(preferred) ? preferred : fallback;
    }

    private String normalizeKeyword(String value) {
        String keyword = Optional.ofNullable(value).map(String::trim).orElse("");
        return keyword.isEmpty() ? null : keyword;
    }

    private User getCurrentUser(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản hiện tại."));
    }

    private Item getOwnedItem(Long userId, Long itemId) {
        Item item = itemRepository.findById(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy offer đã chọn."));
        if (item.getUserId() == null || !userId.equals(item.getUserId())) {
            throw new IllegalArgumentException("Offer này không thuộc tài khoản của bạn.");
        }
        return item;
    }

    private void ensureAvailableOffer(Item offer) {
        if (offer != null && !"AVAILABLE".equalsIgnoreCase(offer.getStatus())) {
            throw new IllegalArgumentException("Offer đã ngừng hoạt động. Vui lòng chọn món khác.");
        }
    }

    private String resolveUsername(Long userId) {
        return userRepository.findById(userId)
                .map(User::getUsername)
                .orElse("user_" + userId);
    }

    private Long resolveConversationId(Long userA, Long userB) {
        return userA != null && userB != null && !userA.equals(userB) ? userB : null;
    }
}
