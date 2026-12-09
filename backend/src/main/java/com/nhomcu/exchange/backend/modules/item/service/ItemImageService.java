package com.nhomcu.exchange.backend.modules.item.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.nhomcu.exchange.backend.common.CloudinaryService;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.model.ItemImage;
import com.nhomcu.exchange.backend.modules.item.repository.ItemImageRepository;
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;

@Service
public class ItemImageService {
    private static final long MAX_IMAGE_SIZE = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/jpeg", "image/png", "image/gif", "image/webp"
    );
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            ".jpg", ".jpeg", ".png", ".gif", ".webp"
    );

    private final ItemRepository itemRepository;
    private final ItemImageRepository itemImageRepository;
    private final CloudinaryService cloudinaryService;
    private final Path uploadRoot;

    public ItemImageService(
            ItemRepository itemRepository,
            ItemImageRepository itemImageRepository,
            CloudinaryService cloudinaryService,
            @Value("${app.uploads.directory:uploads}") String uploadDirectory) {
        this.itemRepository = itemRepository;
        this.itemImageRepository = itemImageRepository;
        this.cloudinaryService = cloudinaryService;
        this.uploadRoot = Path.of(uploadDirectory).toAbsolutePath().normalize();
    }

    /** Tải ảnh mới cho tin đăng lên Cloudinary sau khi xác nhận người dùng sở hữu món đồ. */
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
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Tệp tải lên phải là ảnh.");
        }
        String extension = extension(file.getOriginalFilename());
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new IllegalArgumentException("Chỉ chấp nhận ảnh JPEG, PNG, GIF hoặc WebP.");
        }

        String imageUrl = cloudinaryService.uploadImage(file, "tradehub/items/" + itemId);

        itemImageRepository.findFirstByItemIdOrderByThumbnailDescDisplayOrderAsc(itemId)
                .ifPresent(existing -> {
                    existing.setThumbnail(false);
                    itemImageRepository.save(existing);
                });

        ItemImage image = new ItemImage();
        image.setItemId(itemId);
        image.setImageUrl(imageUrl);
        image.setThumbnail(true);
        image.setDisplayOrder(0);
        return itemImageRepository.save(image);
    }

    /** Xóa toàn bộ ảnh trên Cloudinary (và file cục bộ cũ nếu còn) khi các món đồ bị loại bỏ. */
    public void deleteItemFiles(List<Long> itemIds) {
        if (itemIds == null || itemIds.isEmpty()) {
            return;
        }
        try {
            for (Long itemId : itemIds) {
                cloudinaryService.deleteByPrefix("tradehub/items/" + itemId);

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