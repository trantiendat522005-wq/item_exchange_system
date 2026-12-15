package com.nhomcu.exchange.backend.modules.item.service;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nhomcu.exchange.backend.modules.item.dto.ItemRequest;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.model.ItemImage;
import com.nhomcu.exchange.backend.modules.item.repository.ItemImageRepository;
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;

@Service
public class ItemService {

    private static final Set<String> EDITABLE_STATUSES =
            Set.of("AVAILABLE", "PENDING_APPROVAL", "REJECTED", "HIDDEN");
    private static final Set<String> HIDEABLE_STATUSES =
            Set.of("AVAILABLE", "PENDING_APPROVAL", "REJECTED");

    private final ItemRepository itemRepository;
    private final ItemImageRepository itemImageRepository;

    public ItemService(ItemRepository itemRepository, ItemImageRepository itemImageRepository) {
        this.itemRepository = itemRepository;
        this.itemImageRepository = itemImageRepository;
    }

    // Lấy toàn bộ danh sách đồ đang sẵn sàng giao dịch
    /** Lấy các món đồ đang ở trạng thái có thể trao đổi. */
    public List<Item> getAllAvailableItems() {
        return attachThumbnails(itemRepository.findByStatus("AVAILABLE"));
    }

    /** Lấy toàn bộ tin đăng thuộc một người dùng, kể cả tin chưa công khai. */
    public List<Item> getItemsByUserId(Long userId) {
        return attachThumbnails(itemRepository.findByUserId(userId));
    }

    /** Lấy chi tiết một món đồ kèm URL ảnh đại diện từ Cloudinary. */
    public Item getItemById(Long itemId) {
        Item item = itemRepository.findById(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy món đồ."));
        itemImageRepository.findFirstByItemIdOrderByThumbnailDescDisplayOrderAsc(itemId)
                .ifPresent(img -> item.setImageUrl(img.getImageUrl()));
        return item;
    }

    private List<Item> attachThumbnails(List<Item> items) {
        if (items == null || items.isEmpty()) {
            return items;
        }
        List<Long> itemIds = items.stream()
                .map(Item::getItemId)
                .toList();

        Map<Long, String> thumbnailByItemId = new HashMap<>();
        for (ItemImage image : itemImageRepository.findByItemIdInOrderByThumbnailDescDisplayOrderAsc(itemIds)) {
            thumbnailByItemId.putIfAbsent(image.getItemId(), image.getImageUrl());
        }

        for (Item item : items) {
            item.setImageUrl(thumbnailByItemId.get(item.getItemId()));
        }
        return items;
    }

    // Tạo slug đơn giản từ tiêu đề
    private String generateSlug(String title) {
        return title.toLowerCase()
                .replaceAll("[àáạảãâấầẩẫậăắằẳẵặ]", "a")
                .replaceAll("[èéẹẻẽêếềểễệ]", "e")
                .replaceAll("[ìíỉĩị]", "i")
                .replaceAll("[òóọỏõôốồổỗộơớờởỡợ]", "o")
                .replaceAll("[ùúủũụưứừửữự]", "u")
                .replaceAll("[ỳýỷỹỵ]", "y")
                .replaceAll("đ", "d")
                .replaceAll("[^a-z0-9\\s]", "")
                .replaceAll("\\s+", "-");
    }

    // Xử lý logic đăng đồ mới
    /** Tạo tin đăng mới từ dữ liệu form và gán chủ sở hữu đang đăng nhập. */
    public Item createItem(ItemRequest request, Long userId) {
        Item item = new Item();
        item.setUserId(userId);
        applyRequest(item, request);
        item.setSlug(generateSlug(request.getTitle()) + "-" + System.currentTimeMillis());
        item.setStatus("PENDING_APPROVAL");
        return itemRepository.save(item);
    }

    /** Cập nhật tin đăng khi người gọi là chủ sở hữu và tin còn chỉnh sửa được. */
    @Transactional
    public Item updateOwnedItem(Long itemId, Long ownerId, ItemRequest request) {
        Item item = itemRepository.findById(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy món đồ."));
        if (!ownerId.equals(item.getUserId()) || !hasStatus(item, EDITABLE_STATUSES)) {
            throw new IllegalArgumentException("Không tìm thấy bài đăng có thể chỉnh sửa thuộc tài khoản của bạn.");
        }

        applyRequest(item, request);
        item.setSlug(generateSlug(request.getTitle()) + "-" + item.getItemId());
        item.setStatus("PENDING_APPROVAL");
        return itemRepository.save(item);
    }

    /** Ẩn tin đăng khỏi danh sách trao đổi thay vì xóa dữ liệu. */
    @Transactional
    public void hideOwnedItem(Long itemId, Long ownerId) {
        Item item = itemRepository.findById(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy món đồ."));
        if (!ownerId.equals(item.getUserId()) || !hasStatus(item, HIDEABLE_STATUSES)) {
            throw new IllegalArgumentException("Không tìm thấy bài đăng có thể ẩn thuộc tài khoản của bạn.");
        }
        item.setStatus("HIDDEN");
        itemRepository.save(item);
    }

    private boolean hasStatus(Item item, Set<String> statuses) {
        return item.getStatus() != null
                && statuses.contains(item.getStatus().toUpperCase(Locale.ROOT));
    }

    private void applyRequest(Item item, ItemRequest request) {
        item.setCategoryId(request.getCategoryId());
        item.setTitle(request.getTitle());
        item.setDescription(request.getDescription());
        item.setBrand(request.getBrand());
        item.setConditionStatus(request.getConditionStatus());
        item.setEstimatedValue(request.getEstimatedValue());
        item.setExchangePreference(request.getExchangePreference());
        item.setPreferredCategoryId(request.getPreferredCategoryId());
        item.setTradeMethod(request.getTradeMethod());
        item.setAddress(request.getAddress());
        item.setDistrict(request.getDistrict());
        item.setCity(request.getCity());
        item.setLatitude(request.getLatitude());
        item.setLongitude(request.getLongitude());
    }
}