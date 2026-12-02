package com.nhomcu.exchange.backend.modules.item.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.nhomcu.exchange.backend.modules.item.dto.ItemRequest;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;

@ExtendWith(MockitoExtension.class)
class ItemServiceTest {

    @Mock
    private ItemRepository itemRepository;

    private ItemService itemService;

    @BeforeEach
    void setUp() {
        itemService = new ItemService(itemRepository);
    }

    @Test
    void updateOwnedItemResubmitsChangesForApproval() {
        Item item = availableItem(7L, 3L);
        when(itemRepository.findById(7L)).thenReturn(Optional.of(item));
        when(itemRepository.save(item)).thenReturn(item);

        Item updated = itemService.updateOwnedItem(7L, 3L, itemRequest("Updated title"));

        assertEquals("Updated title", updated.getTitle());
        assertEquals("updated-title-7", updated.getSlug());
        assertEquals("PENDING_APPROVAL", updated.getStatus());
        verify(itemRepository).save(item);
    }

    @Test
    void createItemSubmitsItForApprovalInsteadOfPublishingImmediately() {
        when(itemRepository.save(any(Item.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Item created = itemService.createItem(itemRequest("New item"), 3L);

        assertEquals("PENDING_APPROVAL", created.getStatus());
        assertEquals(3L, created.getUserId());
    }

    @Test
    void updateOwnedItemRejectsAnotherOwnersItem() {
        Item item = availableItem(7L, 3L);
        when(itemRepository.findById(7L)).thenReturn(Optional.of(item));

        assertThrows(
                IllegalArgumentException.class,
                () -> itemService.updateOwnedItem(7L, 4L, itemRequest("Updated title")));
    }

    @Test
    void updateOwnedItemRejectsListingsAlreadyInTrade() {
        Item item = availableItem(7L, 3L);
        item.setStatus("TRADING");
        when(itemRepository.findById(7L)).thenReturn(Optional.of(item));

        assertThrows(
                IllegalArgumentException.class,
                () -> itemService.updateOwnedItem(7L, 3L, itemRequest("Updated title")));
        verify(itemRepository, never()).save(item);
    }

    @Test
    void hideOwnedItemSetsHiddenStatusWithoutDeletingRecord() {
        Item item = availableItem(7L, 3L);
        when(itemRepository.findById(7L)).thenReturn(Optional.of(item));
        when(itemRepository.save(item)).thenReturn(item);

        itemService.hideOwnedItem(7L, 3L);

        assertEquals("HIDDEN", item.getStatus());
        verify(itemRepository).save(item);
    }

    private Item availableItem(Long itemId, Long ownerId) {
        Item item = new Item();
        item.setItemId(itemId);
        item.setUserId(ownerId);
        item.setStatus("AVAILABLE");
        return item;
    }

    private ItemRequest itemRequest(String title) {
        ItemRequest request = new ItemRequest();
        request.setCategoryId(2);
        request.setTitle(title);
        request.setDescription("Updated description");
        request.setEstimatedValue(BigDecimal.valueOf(100_000));
        request.setCity("Hà Nội");
        return request;
    }
}
