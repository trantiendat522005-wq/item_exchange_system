package com.nhomcu.exchange.backend.modules.item.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nhomcu.exchange.backend.modules.item.dto.ItemRequest;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.model.ItemImage;
import com.nhomcu.exchange.backend.modules.item.repository.ItemImageRepository;
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

@Service
public class ItemService {

    private static final Set<String> EDITABLE_STATUSES =
            Set.of("AVAILABLE", "PENDING_APPROVAL", "REJECTED", "HIDDEN");
    private static final Set<String> HIDEABLE_STATUSES =
            Set.of("AVAILABLE", "PENDING_APPROVAL", "REJECTED");

    private final ItemRepository itemRepository;
    private final ItemImageRepository itemImageRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @Value("${app.location.obfuscation-secret:tradehub-dev-location-salt-2026}")
    private String locationObfuscationSecret;

    public ItemService(ItemRepository itemRepository, ItemImageRepository itemImageRepository) {
        this.itemRepository = itemRepository;
        this.itemImageRepository = itemImageRepository;
    }

    /** Lấy các món đồ công khai kèm ảnh đại diện và tọa độ đã làm mờ để bảo vệ chủ sở hữu. */
    public List<Item> getAllAvailableItems() {
        List<Item> items = attachThumbnails(itemRepository.findByStatus("AVAILABLE"));
        if (items != null) {
            for (Item item : items) {
                maskPublicLocation(item);
            }
        }
        return items;
    }

    /** Lấy toàn bộ tin đăng của chính chủ (giữ nguyên địa chỉ và tọa độ gốc để chỉnh sửa). */
    public List<Item> getItemsByUserId(Long userId) {
        return attachThumbnails(itemRepository.findByUserId(userId));
    }

    /** Lấy chi tiết công khai một món đồ kèm ảnh Cloudinary và tọa độ đã làm mờ. */
    public Item getItemById(Long itemId) {
        Optional<Item> itemOpt = itemRepository.findById(itemId);
        if (itemOpt.isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy món đồ.");
        }
        Item item = itemOpt.get();
        Optional<ItemImage> thumbOpt = itemImageRepository
                .findFirstByItemIdOrderByThumbnailDescDisplayOrderAsc(itemId);
        if (thumbOpt.isPresent()) {
            item.setImageUrl(thumbOpt.get().getImageUrl());
        }
        return maskPublicLocation(item);
    }

    private List<Item> attachThumbnails(List<Item> items) {
        if (items == null || items.isEmpty()) {
            return items;
        }
        List<Long> itemIds = new ArrayList<>();
        for (Item item : items) {
            itemIds.add(item.getItemId());
        }

        Map<Long, String> thumbnailByItemId = new HashMap<>();
        List<ItemImage> images = itemImageRepository
                .findByItemIdInOrderByThumbnailDescDisplayOrderAsc(itemIds);
        for (ItemImage image : images) {
            thumbnailByItemId.putIfAbsent(image.getItemId(), image.getImageUrl());
        }

        for (Item item : items) {
            item.setImageUrl(thumbnailByItemId.get(item.getItemId()));
        }
        return items;
    }

    /** Detach entity, xóa địa chỉ chi tiết và dịch chuyển tọa độ cố định 450m - 750m. */
    private Item maskPublicLocation(Item item) {
        if (item == null) {
            return null;
        }
        if (entityManager != null && entityManager.contains(item)) {
            entityManager.detach(item);
        }
        item.setAddress(null);

        Double lat = item.getLatitude();
        Double lng = item.getLongitude();
        if (lat != null && lng != null) {
            double[] offset = computeDeterministicOffset(item.getItemId(), lat);
            double blurredLat = Math.round((lat + offset[0]) * 1_000_000.0) / 1_000_000.0;
            double blurredLng = Math.round((lng + offset[1]) * 1_000_000.0) / 1_000_000.0;
            item.setLatitude(blurredLat);
            item.setLongitude(blurredLng);
        }
        return item;
    }

    private double[] computeDeterministicOffset(Long itemId, double lat) {
        String seed = (itemId == null ? "0" : String.valueOf(itemId)) + ":" + locationObfuscationSecret;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(seed.getBytes(StandardCharsets.UTF_8));

            long rawRadius = ((hash[0] & 0xFFL) << 24)
                    | ((hash[1] & 0xFFL) << 16)
                    | ((hash[2] & 0xFFL) << 8)
                    | (hash[3] & 0xFFL);
            long rawAngle = ((hash[4] & 0xFFL) << 24)
                    | ((hash[5] & 0xFFL) << 16)
                    | ((hash[6] & 0xFFL) << 8)
                    | (hash[7] & 0xFFL);

            double u1 = (double) rawRadius / 4294967296.0;
            double u2 = (double) rawAngle / 4294967296.0;

            double radiusMeters = 450.0 + (u1 * 300.0);
            double angleRad = u2 * 2.0 * Math.PI;

            double clampedLat = Math.max(-85.0, Math.min(85.0, lat));
            double dLat = (radiusMeters * Math.cos(angleRad)) / 111320.0;
            double dLng = (radiusMeters * Math.sin(angleRad))
                    / (111320.0 * Math.cos(Math.toRadians(clampedLat)));
            return new double[] { dLat, dLng };
        } catch (NoSuchAlgorithmException ex) {
            return new double[] { 0.0045, 0.0045 };
        }
    }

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
        Optional<Item> itemOpt = itemRepository.findById(itemId);
        if (itemOpt.isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy món đồ.");
        }
        Item item = itemOpt.get();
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
        Optional<Item> itemOpt = itemRepository.findById(itemId);
        if (itemOpt.isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy món đồ.");
        }
        Item item = itemOpt.get();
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