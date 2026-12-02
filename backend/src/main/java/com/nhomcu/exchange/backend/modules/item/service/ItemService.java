package com.nhomcu.exchange.backend.modules.item.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nhomcu.exchange.backend.modules.item.dto.ItemRequest;
import com.nhomcu.exchange.backend.modules.item.model.Item; // Import user repo để lấy id người dùng từ username
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;

@Service
public class ItemService {

    private final ItemRepository itemRepository;

    public ItemService(ItemRepository itemRepository) {
        this.itemRepository = itemRepository;
    }

    // Lấy toàn bộ danh sách đồ đang sẵn sàng giao dịch
    public List<Item> getAllAvailableItems() {
        return itemRepository.findByStatus("AVAILABLE");
    }

    public List<Item> getAvailableItemsByUserId(Long userId) {
        return itemRepository.findByUserIdAndStatus(userId, "AVAILABLE");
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
    public Item createItem(ItemRequest request, Long userId) {
        Item item = new Item();
        item.setUserId(userId);
        applyRequest(item, request);
        item.setSlug(generateSlug(request.getTitle()) + "-" + System.currentTimeMillis());
        item.setStatus("AVAILABLE");
        return itemRepository.save(item);
    }

    @Transactional
    public Item updateAvailableItem(Long itemId, Long ownerId, ItemRequest request) {
        Item item = itemRepository.findById(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy món đồ."));
        if (!ownerId.equals(item.getUserId()) || !"AVAILABLE".equalsIgnoreCase(item.getStatus())) {
            throw new IllegalArgumentException("Không tìm thấy món đồ khả dụng thuộc tài khoản của bạn.");
        }

        applyRequest(item, request);
        item.setSlug(generateSlug(request.getTitle()) + "-" + item.getItemId());
        return itemRepository.save(item);
    }

    @Transactional
    public void hideAvailableItem(Long itemId, Long ownerId) {
        Item item = itemRepository.findById(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy món đồ."));
        if (!ownerId.equals(item.getUserId()) || !"AVAILABLE".equalsIgnoreCase(item.getStatus())) {
            throw new IllegalArgumentException("Không tìm thấy món đồ khả dụng thuộc tài khoản của bạn.");
        }
        item.setStatus("HIDDEN");
        itemRepository.save(item);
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
    }
}