package com.nhomcu.exchange.backend.modules.item.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.model.ItemImage;
import com.nhomcu.exchange.backend.modules.item.repository.ItemImageRepository;
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;

@Service
public class ItemImageService {
    private static final long MAX_IMAGE_SIZE = 5L * 1024 * 1024;
    private final ItemRepository itemRepository;
    private final ItemImageRepository itemImageRepository;
    private final Path uploadRoot;

    public ItemImageService(
            ItemRepository itemRepository,
            ItemImageRepository itemImageRepository,
            @Value("${app.uploads.directory:uploads}") String uploadDirectory) {
        this.itemRepository = itemRepository;
        this.itemImageRepository = itemImageRepository;
        this.uploadRoot = Path.of(uploadDirectory).toAbsolutePath().normalize();
    }

    /** Tải ảnh mới cho tin đăng sau khi xác nhận người dùng sở hữu món đồ. */
    @Transactional
    public ItemImage upload(Long itemId, Long ownerId, MultipartFile file) throws IOException {
        Item item = itemRepository.findById(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy món đồ."));
        if (!ownerId.equals(item.getUserId())) {
            throw new IllegalArgumentException("Bạn không có quyền cập nhật ảnh món đồ này.");
        }
        if (file == null || file.isEmpty() || file.getSize() > MAX_IMAGE_SIZE) {
            throw new IllegalArgumentException("Ảnh phải có dung lượng từ 1 byte đến 5 MB.");
        }
        String contentType = file.getContentType();
        if (contentType == null || !java.util.Set.of(
                "image/jpeg", "image/png", "image/gif", "image/webp")
                .contains(contentType.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Tệp tải lên phải là ảnh.");
        }
        String extension = extension(file.getOriginalFilename());
        if (!java.util.Set.of(".jpg", ".jpeg", ".png", ".gif", ".webp").contains(extension)) {
            throw new IllegalArgumentException("Chỉ chấp nhận ảnh JPEG, PNG, GIF hoặc WebP.");
        }
        Path itemDirectory = uploadRoot.resolve("items").resolve(String.valueOf(itemId)).normalize();
        if (!itemDirectory.startsWith(uploadRoot)) {
            throw new IllegalArgumentException("Đường dẫn lưu ảnh không hợp lệ.");
        }
        Files.createDirectories(itemDirectory);
        String filename = UUID.randomUUID() + extension;
        Path destination = itemDirectory.resolve(filename);
        file.transferTo(destination);

        ItemImage image = new ItemImage();
        image.setItemId(itemId);
        image.setImageUrl("/uploads/items/" + itemId + "/" + filename);
        image.setThumbnail(itemImageRepository.findFirstByItemIdOrderByThumbnailDescDisplayOrderAsc(itemId).isEmpty());
        image.setDisplayOrder((int) itemImageRepository.countByItemId(itemId));
        return itemImageRepository.save(image);
    }

    /** Xóa toàn bộ tệp ảnh vật lý khi các món đồ bị quản trị viên loại bỏ. */
    public void deleteItemFiles(List<Long> itemIds) {
        try {
            for (Long itemId : itemIds) {
                Path itemDirectory = uploadRoot.resolve("items").resolve(String.valueOf(itemId)).normalize();
                if (!itemDirectory.startsWith(uploadRoot)) {
                    throw new IllegalArgumentException("Đường dẫn thư mục ảnh món đồ không hợp lệ.");
                }
                if (Files.exists(itemDirectory)) {
                    try (var paths = Files.walk(itemDirectory)) {
                        for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                            Files.deleteIfExists(path);
                        }
                    }
                }
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Không thể dọn ảnh các tin đăng của tài khoản.", exception);
        }
    }

    private String extension(String originalFilename) {
        if (originalFilename == null) return "";
        String name = Path.of(originalFilename.replace('\\', '/')).getFileName().toString();
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return "";
        String extension = name.substring(dot).toLowerCase(Locale.ROOT);
        return extension.matches("\\.[a-z0-9]{1,10}") ? extension : "";
    }
}
