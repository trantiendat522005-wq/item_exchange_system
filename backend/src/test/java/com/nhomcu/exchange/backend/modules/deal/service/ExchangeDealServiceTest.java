package com.nhomcu.exchange.backend.modules.deal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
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
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.test.util.ReflectionTestUtils;

import com.nhomcu.exchange.backend.modules.chat.model.Conversation;
import com.nhomcu.exchange.backend.modules.chat.repository.ConversationRepository;
import com.nhomcu.exchange.backend.modules.deal.dto.CreateDealRequest;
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

@ExtendWith(MockitoExtension.class)
class ExchangeDealServiceTest {

    @Mock private ExchangeDealRepository dealRepository;
    @Mock private ExchangeOfferItemRepository offerItemRepository;
    @Mock private NotificationRepository notificationRepository;
    @Mock private ItemRepository itemRepository;
    @Mock private UserRepository userRepository;
    @Mock private ConversationRepository conversationRepository;
    @Mock private MatchingPolicy matchingPolicy;
    @Mock private SimpMessagingTemplate messagingTemplate;
    @InjectMocks private ExchangeDealService service;

    private User alice;
    private User bob;
    private Item offer;
    private Item target;
    private final MatchingPolicy.MatchingContext matchingContext =
            new MatchingPolicy.MatchingContext(0, java.util.Map.of(), java.util.Map.of());

    @BeforeEach
    void setUp() {
        alice = user(1L, "alice");
        bob = user(2L, "bob");
        offer = item(10L, 1L, "Bàn phím");
        target = item(20L, 2L, "Tai nghe");
    }

    @Test
    void createStoresDealOfferAndNotifiesTheOtherUser() {
        allowMatching();
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(alice));
        when(itemRepository.findById(10L)).thenReturn(Optional.of(offer));
        when(itemRepository.findById(20L)).thenReturn(Optional.of(target));
        when(dealRepository.findFirstByRequesterIdAndTargetItemIdAndStatus(1L, 20L, "PENDING"))
                .thenReturn(Optional.empty());
        when(dealRepository.save(any(ExchangeDeal.class))).thenAnswer(invocation -> {
            ExchangeDeal saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "dealId", 70L);
            return saved;
        });
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));
        when(offerItemRepository.findFirstByDealId(70L))
                .thenReturn(Optional.of(new ExchangeOfferItem(70L, 10L)));
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(conversationRepository.findByUserLowIdAndUserHighId(1L, 2L)).thenReturn(Optional.empty());

        TransactionSynchronizationManager.initSynchronization();
        try {
            var result = service.create("alice", new CreateDealRequest(10L, 20L, "Đổi trực tiếp"));

            assertEquals(70L, result.dealId());
            assertEquals("PENDING", result.status());
            assertEquals("Bàn phím", result.offeredItemTitle());
            assertEquals("Tai nghe", result.targetItemTitle());
            verify(offerItemRepository).save(any(ExchangeOfferItem.class));
            verify(notificationRepository).save(any(Notification.class));
            verify(messagingTemplate, never()).convertAndSendToUser(
                    any(String.class), any(String.class), any());

            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit);
            verify(messagingTemplate).convertAndSendToUser(
                    org.mockito.ArgumentMatchers.eq("bob"),
                    org.mockito.ArgumentMatchers.eq("/queue/matches"),
                    any());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void websocketDeliveryFailureDoesNotFailDealCreationAfterCommit() {
        allowMatching();
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(alice));
        when(itemRepository.findById(10L)).thenReturn(Optional.of(offer));
        when(itemRepository.findById(20L)).thenReturn(Optional.of(target));
        when(dealRepository.findFirstByRequesterIdAndTargetItemIdAndStatus(1L, 20L, "PENDING"))
                .thenReturn(Optional.empty());
        when(dealRepository.save(any(ExchangeDeal.class))).thenAnswer(invocation -> {
            ExchangeDeal saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "dealId", 70L);
            return saved;
        });
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));
        when(offerItemRepository.findFirstByDealId(70L))
                .thenReturn(Optional.of(new ExchangeOfferItem(70L, 10L)));
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(conversationRepository.findByUserLowIdAndUserHighId(1L, 2L)).thenReturn(Optional.empty());
        doThrow(new MessageDeliveryException("WebSocket transport unavailable"))
                .when(messagingTemplate)
                .convertAndSendToUser(eq("bob"), eq("/queue/matches"), any());

        TransactionSynchronizationManager.initSynchronization();
        try {
            var result = service.create("alice", new CreateDealRequest(10L, 20L, "Đổi trực tiếp"));

            assertEquals(70L, result.dealId());
            assertDoesNotThrow(() -> TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit));
            verify(notificationRepository).save(any(Notification.class));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void receiverCanAcceptAndOpensConversationForBothUsers() {
        allowMatching();
        ExchangeDeal deal = deal();
        Conversation conversation = new Conversation();
        conversation.setConversationId(90L);
        when(userRepository.findByUsername("bob")).thenReturn(Optional.of(bob));
        when(dealRepository.findById(70L)).thenReturn(Optional.of(deal));
        when(offerItemRepository.findFirstByDealId(70L))
                .thenReturn(Optional.of(new ExchangeOfferItem(70L, 10L)));
        when(itemRepository.findById(10L)).thenReturn(Optional.of(offer));
        when(itemRepository.findById(20L)).thenReturn(Optional.of(target));
        when(conversationRepository.findByUserLowIdAndUserHighId(1L, 2L))
                .thenReturn(Optional.empty(), Optional.of(conversation));
        when(conversationRepository.save(any(Conversation.class))).thenReturn(conversation);
        when(dealRepository.save(any(ExchangeDeal.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));

        var result = service.accept("bob", 70L);

        assertEquals("ACCEPTED", result.status());
        assertEquals(90L, result.conversationId());
        assertEquals("TRADING", offer.getStatus());
        assertEquals("TRADING", target.getStatus());
        verify(notificationRepository).save(any(Notification.class));
        verify(messagingTemplate).convertAndSendToUser(
                org.mockito.ArgumentMatchers.eq("alice"),
                org.mockito.ArgumentMatchers.eq("/queue/matches"),
                any());
    }

    @Test
    void receiverCanRejectAndRequesterIsNotified() {
        ExchangeDeal deal = deal();
        when(userRepository.findByUsername("bob")).thenReturn(Optional.of(bob));
        when(dealRepository.findById(70L)).thenReturn(Optional.of(deal));
        when(offerItemRepository.findFirstByDealId(70L))
                .thenReturn(Optional.of(new ExchangeOfferItem(70L, 10L)));
        when(itemRepository.findById(10L)).thenReturn(Optional.of(offer));
        when(itemRepository.findById(20L)).thenReturn(Optional.of(target));
        when(dealRepository.save(any(ExchangeDeal.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));
        when(conversationRepository.findByUserLowIdAndUserHighId(1L, 2L)).thenReturn(Optional.empty());

        var result = service.reject("bob", 70L);

        assertEquals("REJECTED", result.status());
        verify(notificationRepository).save(any(Notification.class));
        verify(messagingTemplate).convertAndSendToUser(
                org.mockito.ArgumentMatchers.eq("alice"),
                org.mockito.ArgumentMatchers.eq("/queue/matches"),
                any());
    }

    private ExchangeDeal deal() {
        ExchangeDeal deal = new ExchangeDeal();
        ReflectionTestUtils.setField(deal, "dealId", 70L);
        deal.setRequesterId(1L);
        deal.setReceiverId(2L);
        deal.setTargetItemId(20L);
        deal.setStatus("PENDING");
        return deal;
    }

    private void allowMatching() {
        when(matchingPolicy.createContext(anyList())).thenReturn(matchingContext);
        when(matchingPolicy.tradeMethodsCompatibleForExchange("BOTH", "BOTH")).thenReturn(true);
        when(matchingPolicy.wants(offer, target, matchingContext)).thenReturn(true);
        when(matchingPolicy.wants(target, offer, matchingContext)).thenReturn(true);
    }

    private User user(Long id, String username) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setFullName(username);
        return user;
    }

    private Item item(Long id, Long ownerId, String title) {
        Item item = new Item();
        item.setItemId(id);
        item.setUserId(ownerId);
        item.setTitle(title);
        item.setCategoryId(1);
        item.setDescription("");
        item.setEstimatedValue(BigDecimal.ZERO);
        item.setStatus("AVAILABLE");
        item.setTradeMethod("BOTH");
        return item;
    }
}
