package com.nhomcu.exchange.backend.modules.user.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.Locale;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ProfileMediaService {

    // Giới hạn dung lượng để tránh lưu hoặc xử lý tệp ảnh quá lớn.
    private static final long MAX_IMAGE_SIZE = 5L * 1024 * 1024;
    private final Path uploadRoot;

    public ProfileMediaService(@Value("${app.uploads.directory:uploads}") String uploadDirectory) {
        uploadRoot = Path.of(uploadDirectory).toAbsolutePath().normalize();
    }

    /** Kiểm tra và lưu ảnh đại diện hoặc ảnh bìa theo thư mục của tài khoản. */
    public String storeProfileImage(Long userId, String imageKind, MultipartFile image) {
        if (image == null || image.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng chọn ảnh cần tải lên.");
        }
        if (image.getSize() > MAX_IMAGE_SIZE) {
            throw new IllegalArgumentException("Ảnh không được vượt quá 5 MB.");
        }

        String extension = switch (String.valueOf(image.getContentType()).toLowerCase(Locale.ROOT)) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> throw new IllegalArgumentException("Chỉ chấp nhận ảnh JPG, PNG hoặc WebP.");
        };
        Path userDirectory = uploadRoot.resolve(String.valueOf(userId)).normalize();
        if (!userDirectory.startsWith(uploadRoot)) {
            throw new IllegalArgumentException("Đường dẫn lưu ảnh không hợp lệ.");
        }

        String filename = imageKind + "-" + UUID.randomUUID() + extension;
        Path destination = userDirectory.resolve(filename).normalize();
        if (!destination.startsWith(uploadRoot)) {
            throw new IllegalArgumentException("Tên tệp ảnh không hợp lệ.");
        }

        try {
            Files.createDirectories(userDirectory);
            try (var input = image.getInputStream()) {
                Files.copy(input, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Không thể lưu ảnh hồ sơ.", exception);
        }
        return "/uploads/" + userId + "/" + filename;
    }

    /** Xóa ảnh cũ trên máy chủ khi URL thuộc thư mục uploads hợp lệ. */
    public void deleteLocalImage(String imageUrl) {
        if (imageUrl == null || !imageUrl.startsWith("/uploads/")) {
            return;
        }
        Path imagePath = uploadRoot.resolve(imageUrl.substring("/uploads/".length())).normalize();
        if (!imagePath.startsWith(uploadRoot)) {
            throw new IllegalArgumentException("Đường dẫn ảnh cần xóa không hợp lệ.");
        }
        try {
            Files.deleteIfExists(imagePath);
        } catch (IOException exception) {
            throw new IllegalStateException("Không thể dọn ảnh hồ sơ cũ.", exception);
        }
    }

    /** Dọn toàn bộ thư mục media khi tài khoản bị quản trị viên xóa. */
    public void deleteUserFiles(Long userId) {
        Path userDirectory = uploadRoot.resolve(String.valueOf(userId)).normalize();
        if (!userDirectory.startsWith(uploadRoot)) {
            throw new IllegalArgumentException("Đường dẫn thư mục hồ sơ không hợp lệ.");
        }
        try {
            if (Files.exists(userDirectory)) {
                try (var paths = Files.walk(userDirectory)) {
                    for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(path);
                    }
                }
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Không thể dọn ảnh hồ sơ của tài khoản.", exception);
        }
    }
}
