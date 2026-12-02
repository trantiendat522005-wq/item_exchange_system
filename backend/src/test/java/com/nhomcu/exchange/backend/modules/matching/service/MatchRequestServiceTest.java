package com.nhomcu.exchange.backend.modules.matching.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import com.nhomcu.exchange.backend.modules.chat.model.Conversation;
import com.nhomcu.exchange.backend.modules.chat.repository.ConversationRepository;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.repository.ItemImageRepository;
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;
import com.nhomcu.exchange.backend.modules.matching.dto.CreateMatchRequest;
import com.nhomcu.exchange.backend.modules.matching.model.MatchRequestStatus;
import com.nhomcu.exchange.backend.modules.matching.model.PersistentMatchRequest;
import com.nhomcu.exchange.backend.modules.matching.repository.PersistentMatchRequestRepository;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class MatchRequestServiceTest {
    @Mock private ItemRepository itemRepository;
    @Mock private ItemImageRepository itemImageRepository;
    @Mock private UserRepository userRepository;
    @Mock private PersistentMatchRequestRepository matchRequestRepository;
    @Mock private ConversationRepository conversationRepository;
    @Mock private SimpMessagingTemplate messagingTemplate;
    @Mock private MatchingPolicy matchingPolicy;
    @InjectMocks private MatchRequestService service;

    private Item aliceOffer;
    private Item bobOffer;
    private User alice;
    private User bob;
    private final MatchingPolicy.MatchingContext matchingContext =
            new MatchingPolicy.MatchingContext(0, java.util.Map.of(), java.util.Map.of());

    @BeforeEach
    void setUp() {
        alice = user(1L, "alice");
        bob = user(2L, "bob");
        aliceOffer = item(10L, 1L, 2, "Camera", "phone");
        bobOffer = item(20L, 2L, 1, "Phone", "camera");
        when(matchingPolicy.createContext(anyList())).thenReturn(matchingContext);
        when(matchingPolicy.tradeMethodsCompatibleForExchange("BOTH", "BOTH")).thenReturn(true);
        when(matchingPolicy.wants(aliceOffer, bobOffer, matchingContext)).thenReturn(true);
        when(matchingPolicy.wants(bobOffer, aliceOffer, matchingContext)).thenReturn(true);
    }

    @Test
    void createRejectsItemsThatDoNotMutuallyMatch() {
        bobOffer.setExchangePreference("a bicycle");
        bobOffer.setPreferredCategoryId(99);
        when(matchingPolicy.wants(bobOffer, aliceOffer, matchingContext)).thenReturn(false);
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(alice));
        when(itemRepository.findById(10L)).thenReturn(Optional.of(aliceOffer));
        when(itemRepository.findById(20L)).thenReturn(Optional.of(bobOffer));

        assertThrows(IllegalArgumentException.class,
                () -> service.create("alice", new CreateMatchRequest(10L, 20L)));
    }

    @Test
    void createRejectsAnExistingPairIncludingTheReverseDirection() {
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(alice));
        when(itemRepository.findById(10L)).thenReturn(Optional.of(aliceOffer));
        when(itemRepository.findById(20L)).thenReturn(Optional.of(bobOffer));
        when(matchRequestRepository.findByPairKey("10:20"))
                .thenReturn(Optional.of(new PersistentMatchRequest()));

        assertThrows(IllegalArgumentException.class,
                () -> service.create("alice", new CreateMatchRequest(10L, 20L)));
        when(userRepository.findByUsername("bob")).thenReturn(Optional.of(bob));
        assertThrows(IllegalArgumentException.class,
                () -> service.create("bob", new CreateMatchRequest(20L, 10L)));
    }

    @Test
    void acceptMarksItemsMatchedAndCreatesConversation() {
        PersistentMatchRequest request = new PersistentMatchRequest();
        request.setRequesterUserId(1L);
        request.setOfferedItemId(10L);
        request.setRequestedItemId(20L);
        when(matchRequestRepository.findById(5L)).thenReturn(Optional.of(request));
        when(userRepository.findByUsername("bob")).thenReturn(Optional.of(bob));
        when(itemRepository.findById(10L)).thenReturn(Optional.of(aliceOffer));
        when(itemRepository.findById(20L)).thenReturn(Optional.of(bobOffer));
        when(conversationRepository.findByUserLowIdAndUserHighId(1L, 2L)).thenReturn(Optional.empty());
        when(conversationRepository.save(any(Conversation.class))).thenAnswer(invocation -> {
            Conversation saved = invocation.getArgument(0);
            saved.setConversationId(50L);
            return saved;
        });
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));
        when(matchRequestRepository.save(any(PersistentMatchRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        PersistentMatchRequest result = service.accept("bob", 5L);

        assertEquals(MatchRequestStatus.MATCHED, result.getStatus());
        assertEquals(50L, result.getConversationId());
        assertEquals("TRADING", aliceOffer.getStatus());
        assertEquals("TRADING", bobOffer.getStatus());
        verify(conversationRepository).save(any(Conversation.class));
    }

    private User user(Long id, String username) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        return user;
    }

    private Item item(Long id, Long ownerId, Integer preferredCategory, String title, String preference) {
        Item item = new Item();
        item.setItemId(id);
        item.setUserId(ownerId);
        item.setCategoryId(ownerId.equals(1L) ? 1 : 2);
        item.setPreferredCategoryId(preferredCategory);
        item.setTitle(title);
        item.setExchangePreference(preference);
        item.setTradeMethod("BOTH");
        item.setEstimatedValue(BigDecimal.ZERO);
        item.setStatus("AVAILABLE");
        return item;
    }
}
