package com.nhomcu.exchange.backend.modules.item.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.nhomcu.exchange.backend.common.ApiResponse;
import com.nhomcu.exchange.backend.modules.item.dto.ItemRequest;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.model.ItemImage;
import com.nhomcu.exchange.backend.modules.item.service.ItemImageService;
import com.nhomcu.exchange.backend.modules.item.service.ItemService;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/items")

public class ItemController {

    private final ItemService itemService;
    private final ItemImageService itemImageService;
    private final UserRepository userRepository;

    public ItemController(ItemService itemService, ItemImageService itemImageService, UserRepository userRepository) {
        this.itemService = itemService;
        this.itemImageService = itemImageService;
        this.userRepository = userRepository;
    }

    /**
     * API Công khai: Lấy danh sách tất cả món đồ đang sẵn sàng trao đổi
     * GET http://localhost:8080/api/items
     */
    @GetMapping
    public ResponseEntity<ApiResponse<List<Item>>> getAvailableItems() {
        List<Item> items = itemService.getAllAvailableItems();
        return ResponseEntity.ok(ApiResponse.success(items, "Lấy danh sách đồ thành công!"));
    }

    /** Lấy tin đăng thuộc người dùng đang đăng nhập. */
    @GetMapping("/mine")
    public ResponseEntity<ApiResponse<List<Item>>> getMyItems(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.status(401).body(
                ApiResponse.error(401, "Chưa đăng nhập", "Vui lòng đăng nhập để xem món đồ của bạn!")
            );
        }

        String currentUsername = authentication.getName();
        User user = userRepository.findByUsername(currentUsername)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy thông tin người dùng!"));

        List<Item> myItems = itemService.getItemsByUserId(user.getId());

        return ResponseEntity.ok(ApiResponse.success(myItems, "Lấy danh sách đồ của bạn thành công!"));
    }
    /**
     * API Bảo vệ: Đăng tải món đồ mới lên sàn (Yêu cầu gửi kèm Token JWT ở Header)
     * POST http://localhost:8080/api/items
     */
    @PostMapping
    public ResponseEntity<ApiResponse<Item>> createNewItem(@Valid @RequestBody ItemRequest request, 
                                                           Authentication authentication) {
        try {
            // Lấy username của người đang đăng nhập từ Spring Security Context (đã được trích xuất qua JwtTokenFilter)
            String currentUsername = authentication.getName();
            User user = userRepository.findByUsername(currentUsername)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy thông tin người dùng!"));

            Item newItem = itemService.createItem(request, user.getId()); // Đổi từ getUserId() thành getId() (hoặc kiểm tra lại getter trong User.java)
            return ResponseEntity.ok(ApiResponse.success(newItem, "Đã gửi bài đăng để admin kiểm duyệt."));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(
                ApiResponse.error(400, "Đăng đồ thất bại", e.getMessage())
            );
        }
    }

    /** Cập nhật tin đăng sau khi xác nhận quyền sở hữu. */
    @PutMapping("/{itemId}")
    public ResponseEntity<ApiResponse<Item>> updateItem(
            @PathVariable Long itemId,
            @Valid @RequestBody ItemRequest request,
            Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getName())) {
            return ResponseEntity.status(401).body(
                    ApiResponse.error(401, "Chưa đăng nhập", "Vui lòng đăng nhập để sửa món đồ."));
        }
        try {
            User user = userRepository.findByUsername(authentication.getName())
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thông tin người dùng."));
            Item updatedItem = itemService.updateOwnedItem(itemId, user.getId(), request);
            return ResponseEntity.ok(ApiResponse.success(updatedItem, "Cập nhật món đồ thành công."));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(400, "Cập nhật món đồ thất bại", ex.getMessage()));
        }
    }

    /** Ẩn tin đăng của chủ sở hữu khỏi danh sách trao đổi công khai. */
    @DeleteMapping("/{itemId}")
    public ResponseEntity<ApiResponse<Void>> hideItem(
            @PathVariable Long itemId,
            Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getName())) {
            return ResponseEntity.status(401).body(
                    ApiResponse.error(401, "Chưa đăng nhập", "Vui lòng đăng nhập để xóa món đồ."));
        }
        try {
            User user = userRepository.findByUsername(authentication.getName())
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thông tin người dùng."));
            itemService.hideOwnedItem(itemId, user.getId());
            return ResponseEntity.ok(ApiResponse.success(null, "Đã ẩn món đồ khỏi danh sách trao đổi."));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(400, "Xóa món đồ thất bại", ex.getMessage()));
        }
    }

    /** Tải thêm ảnh cho tin đăng do người dùng sở hữu. */
    @PostMapping("/{itemId}/images")
    public ResponseEntity<ApiResponse<ItemImage>> uploadImage(
            @PathVariable Long itemId,
            @RequestParam("file") MultipartFile file,
            Authentication authentication) {
        try {
            User user = userRepository.findByUsername(authentication.getName())
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thông tin người dùng."));
            ItemImage image = itemImageService.upload(itemId, user.getId(), file);
            return ResponseEntity.ok(ApiResponse.success(image, "Tải ảnh món đồ thành công."));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, "Không thể tải ảnh", ex.getMessage()));
        } catch (java.io.IOException ex) {
            return ResponseEntity.internalServerError()
                    .body(ApiResponse.error(500, "Không thể tải ảnh", "Lỗi lưu trữ tệp."));
        }
    }

    @GetMapping("/{itemId}")
    public ResponseEntity<ApiResponse<Item>> getItemById(@PathVariable Long itemId) {
        return ResponseEntity.ok(ApiResponse.success(
                itemService.getItemById(itemId),
                "Lấy chi tiết món đồ thành công!"
        ));
    }
}
