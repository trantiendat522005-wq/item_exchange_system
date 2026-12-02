package com.nhomcu.exchange.backend.modules.matching.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.model.ItemImage;
import com.nhomcu.exchange.backend.modules.item.repository.ItemImageRepository;
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;
import com.nhomcu.exchange.backend.modules.item.repository.CategoryRepository;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchCandidateResponse;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchResultResponse;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchSwipeRequest;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchingQueryRequest;
import com.nhomcu.exchange.backend.modules.matching.model.MatchSwipe;
import com.nhomcu.exchange.backend.modules.matching.repository.MatchSwipeRepository;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class RuleBasedMatchingServiceImplTest {

    @Mock
    private ItemRepository itemRepository;

    @Mock
    private ItemImageRepository itemImageRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private MatchSwipeRepository matchSwipeRepository;

    @Mock
    private CategoryRepository categoryRepository;

    private MatchingPolicy matchingPolicy;

    private RuleBasedMatchingServiceImpl service;

    private User alice;
    private User bob;

    @BeforeEach
    void setUp() {
        alice = user(1L, "alice");
        bob = user(2L, "bob");
        matchingPolicy = new MatchingPolicy(categoryRepository);
        service = new RuleBasedMatchingServiceImpl(
                itemRepository, itemImageRepository, userRepository, matchSwipeRepository, matchingPolicy);
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(alice));
    }

    @Test
    void swipedCandidateRemainsSearchableWhileItsPostIsAvailable() {
        Item candidate = item(20L, 2L, "Tai nghe", "AVAILABLE");
        when(itemRepository.findAll()).thenReturn(List.of(candidate));

        List<?> results = service.findCandidates("alice", new MatchingQueryRequest(null, "tai nghe"));

        assertEquals(1, results.size());
        verify(matchSwipeRepository, never()).findBySwiperUserId(1L);
    }

    @Test
    void displayedKeyboardAndMouseItemsAllowExchangeWhenEitherAlternativeMatches() {
        Item myOffer = item(7L, 1L, "chuột không dây", "AVAILABLE");
        myOffer.setExchangePreference("bàn phím cơ");
        Item candidate = item(1L, 2L, "Bàn phím cơ Keychron K2", "AVAILABLE");
        candidate.setExchangePreference("Muốn đổi sang tai nghe chụp tai hoặc chuột không dây");
        when(itemRepository.findById(7L)).thenReturn(Optional.of(myOffer));
        when(itemRepository.findAll()).thenReturn(trainedCorpus(candidate, myOffer));

        List<MatchCandidateResponse> results = service.findCandidates(
                "alice", new MatchingQueryRequest(7L, "bàn phím"));

        assertEquals(1, results.size());
        assertTrue(results.get(0).partnerWantedMatchesMyOffer());
        assertTrue(results.get(0).myOfferWantsCandidate());
        assertTrue(results.get(0).canRequestExchange());
    }

    @Test
    void offerSearchExcludesItemsWhenOnlyTheOtherOwnerWantsTheOffer() {
        Item myOffer = item(7L, 1L, "Chuột không dây", "AVAILABLE");
        myOffer.setExchangePreference("Máy ảnh");
        Item candidate = item(1L, 2L, "Bàn phím cơ Keychron K2", "AVAILABLE");
        candidate.setExchangePreference("Muốn đổi sang tai nghe chụp tai hoặc chuột không dây");
        when(itemRepository.findById(7L)).thenReturn(Optional.of(myOffer));
        when(itemRepository.findAll()).thenReturn(trainedCorpus(candidate, myOffer));

        List<MatchCandidateResponse> results = service.findCandidates(
                "alice", new MatchingQueryRequest(7L, null));

        assertTrue(results.isEmpty());
    }

    @Test
    void flexibleOwnerCanMatchWhenTheOtherDirectionIsSpecificAndCompatible() {
        Item myOffer = item(7L, 1L, "Tai nghe", "AVAILABLE");
        myOffer.setExchangePreference("Bàn phím");
        Item candidate = item(1L, 2L, "Bàn phím cơ", "AVAILABLE");
        candidate.setExchangePreference(null);
        when(itemRepository.findById(7L)).thenReturn(Optional.of(myOffer));
        when(itemRepository.findAll()).thenReturn(trainedCorpus(candidate, myOffer));
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));

        List<MatchCandidateResponse> results = service.findCandidates(
                "alice", new MatchingQueryRequest(7L, null));

        assertEquals(1, results.size());
        assertTrue(results.get(0).partnerWantedMatchesMyOffer());
        assertTrue(results.get(0).myOfferWantsCandidate());
        assertTrue(results.get(0).canRequestExchange());
    }

    @Test
    void sellOnlyItemsAreExcludedFromExchangeSuggestions() {
        Item myOffer = item(7L, 1L, "Tai nghe", "AVAILABLE");
        myOffer.setExchangePreference("Bàn phím");
        Item candidate = item(1L, 2L, "Bàn phím cơ", "AVAILABLE");
        candidate.setExchangePreference("Tai nghe");
        candidate.setTradeMethod("SELL");
        when(itemRepository.findById(7L)).thenReturn(Optional.of(myOffer));
        when(itemRepository.findAll()).thenReturn(trainedCorpus(candidate, myOffer));

        List<MatchCandidateResponse> results = service.findCandidates(
                "alice", new MatchingQueryRequest(7L, null));

        assertTrue(results.isEmpty());
    }

    @Test
    void wantedOnlySearchDoesNotRequireTheCandidateToWantTheOffer() {
        Item candidate = item(20L, 2L, "Bàn phím cơ", "AVAILABLE");
        candidate.setExchangePreference("Máy ảnh");
        ItemImage thumbnail = new ItemImage();
        thumbnail.setImageUrl("https://images.example/item-20.jpg");
        when(itemRepository.findAll()).thenReturn(List.of(candidate));
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));
        when(itemImageRepository.findFirstByItemIdOrderByThumbnailDescDisplayOrderAsc(20L))
                .thenReturn(Optional.of(thumbnail));

        List<MatchCandidateResponse> results = service.findCandidates(
                "alice",
                new MatchingQueryRequest(null, "bàn phím cơ")
        );

        assertEquals(1, results.size());
        assertEquals(1, results.get(0).categoryId());
        assertEquals("https://images.example/item-20.jpg", results.get(0).thumbnailUrl());
        assertTrue(results.get(0).wantedMatchesPartnerOffer());
    }

    @Test
    void candidatesCanBeFilteredByMyOfferMatchingTheOtherUsersWantedItem() {
        Item myOffer = item(10L, 1L, "Bàn phím", "AVAILABLE");
        myOffer.setExchangePreference("Tai nghe");
        Item candidate = item(20L, 2L, "Tai nghe", "AVAILABLE");
        candidate.setCategoryId(2);
        candidate.setExchangePreference("Bàn phím");
        candidate.setPreferredCategoryId(1);
        when(itemRepository.findById(10L)).thenReturn(Optional.of(myOffer));
        when(itemRepository.findAll()).thenReturn(List.of(candidate));
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));

        List<MatchCandidateResponse> results = service.findCandidates(
                "alice",
                new MatchingQueryRequest(10L, null)
        );

        assertEquals(1, results.size());
        assertTrue(results.get(0).partnerWantedMatchesMyOffer());
        assertTrue(results.get(0).myOfferWantsCandidate());
        assertTrue(results.get(0).canRequestExchange());
    }

    @Test
    void combinedCriteriaRequireWantedItemAndPartnerWantingTheOffer() {
        Item myOffer = item(10L, 1L, "Bàn phím", "AVAILABLE");
        myOffer.setExchangePreference("Tai nghe");
        Item bothMatch = item(20L, 2L, "Tai nghe Sony", "AVAILABLE");
        bothMatch.setExchangePreference("Bàn phím");
        Item wantedOnlyMatch = item(30L, 3L, "Tai nghe Bluetooth", "AVAILABLE");
        wantedOnlyMatch.setExchangePreference("Máy ảnh");
        Item offerOnlyMatch = item(40L, 4L, "Máy ảnh Canon", "AVAILABLE");
        offerOnlyMatch.setExchangePreference("Bàn phím");
        when(itemRepository.findById(10L)).thenReturn(Optional.of(myOffer));
        when(itemRepository.findAll()).thenReturn(trainedCorpus(bothMatch, wantedOnlyMatch, offerOnlyMatch));
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));

        List<MatchCandidateResponse> results = service.findCandidates(
                "alice",
                new MatchingQueryRequest(10L, "tai nghe")
        );

        assertEquals(List.of(20L), results.stream().map(MatchCandidateResponse::itemId).toList());
        assertTrue(results.get(0).partnerWantedMatchesMyOffer());
        assertTrue(results.get(0).wantedMatchesPartnerOffer());
        assertTrue(results.get(0).canRequestExchange());
    }

    @Test
    void locationFiltersCandidatesUsingNormalizedCityAndDistrict() {
        Item candidate = item(20L, 2L, "Tai nghe", "AVAILABLE");
        candidate.setCity("Hà Nội");
        candidate.setDistrict("Cầu Giấy");
        when(itemRepository.findAll()).thenReturn(List.of(candidate));

        List<MatchCandidateResponse> results = service.findCandidates(
                "alice",
                new MatchingQueryRequest(null, "tai nghe", "cau giay", "ha noi")
        );

        assertEquals(1, results.size());
        assertEquals("Cầu Giấy", results.get(0).district());

        List<MatchCandidateResponse> wrongDistrict = service.findCandidates(
                "alice",
                new MatchingQueryRequest(null, "tai nghe", "Ba Đình", "Hà Nội")
        );
        assertTrue(wrongDistrict.isEmpty());
    }

    @Test
    void passIsPersistedAndDoesNotCreateAMatch() {
        Item myOffer = item(10L, 1L, "Bàn phím", "AVAILABLE");
        Item target = item(20L, 2L, "Tai nghe", "AVAILABLE");
        when(itemRepository.findById(10L)).thenReturn(Optional.of(myOffer));
        when(itemRepository.findById(20L)).thenReturn(Optional.of(target));
        when(matchSwipeRepository.findBySwiperUserIdAndTargetItemId(1L, 20L))
                .thenReturn(Optional.empty());
        when(matchSwipeRepository.save(any(MatchSwipe.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));

        MatchResultResponse result = service.swipe(
                "alice",
                new MatchSwipeRequest(10L, null, 20L, "PASS")
        );

        ArgumentCaptor<MatchSwipe> swipeCaptor = ArgumentCaptor.forClass(MatchSwipe.class);
        verify(matchSwipeRepository).save(swipeCaptor.capture());
        assertEquals("PASS", swipeCaptor.getValue().getDirection());
        assertEquals("PASSED", result.status());
        assertFalse(result.matched());
    }

    @Test
    void likeCreatesMatchOnlyWhenTheOtherUserLikedTheOppositeItemPair() {
        Item myOffer = item(10L, 1L, "Bàn phím", "AVAILABLE");
        Item target = item(20L, 2L, "Tai nghe", "AVAILABLE");
        when(itemRepository.findById(10L)).thenReturn(Optional.of(myOffer));
        when(itemRepository.findById(20L)).thenReturn(Optional.of(target));
        when(matchSwipeRepository.findBySwiperUserIdAndTargetItemId(1L, 20L))
                .thenReturn(Optional.empty());
        when(matchSwipeRepository.save(any(MatchSwipe.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(matchSwipeRepository.existsBySwiperUserIdAndTargetItemIdAndOfferedItemIdAndDirection(
                2L, 10L, 20L, "LIKE")).thenReturn(true);
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));

        MatchResultResponse result = service.swipe(
                "alice",
                new MatchSwipeRequest(10L, null, 20L, "LIKE")
        );

        assertTrue(result.matched());
        assertEquals("MATCHED", result.status());
        assertEquals(2L, result.conversationId());
    }

    @Test
    void likeRequiresAnOfferToExchange() {
        Item target = item(20L, 2L, "Tai nghe", "AVAILABLE");
        when(itemRepository.findById(20L)).thenReturn(Optional.of(target));

        assertThrows(IllegalArgumentException.class, () -> service.swipe(
                "alice",
                new MatchSwipeRequest(null, "tai nghe", 20L, "LIKE")
        ));
    }

    private User user(Long id, String username) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setFullName(username);
        return user;
    }

    private Item item(Long id, Long ownerId, String title, String status) {
        Item item = new Item();
        item.setItemId(id);
        item.setUserId(ownerId);
        item.setTitle(title);
        item.setCategoryId(1);
        item.setDescription("");
        item.setEstimatedValue(BigDecimal.ZERO);
        item.setStatus(status);
        item.setTradeMethod("BOTH");
        return item;
    }

    private List<Item> trainedCorpus(Item... items) {
        List<Item> corpus = new ArrayList<>();
        for (int index = 0; index < 8; index++) {
            Item commonLanguageItem = item(100L + index, 1L, "Vật dụng trao đổi", "AVAILABLE");
            commonLanguageItem.setDescription(
                    "Mình đang tìm kiếm món đồ để đổi cùng với người khác và muốn trao đổi sản phẩm phù hợp hoặc tìm thêm lựa chọn");
            commonLanguageItem.setExchangePreference("Tôi muốn đổi món đồ với sản phẩm khác");
            corpus.add(commonLanguageItem);
        }
        corpus.addAll(List.of(items));
        return corpus;
    }
}
