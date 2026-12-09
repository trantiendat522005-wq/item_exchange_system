package com.nhomcu.exchange.backend.common;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;

@Service
public class CloudinaryService {

    private static final Logger logger = LoggerFactory.getLogger(CloudinaryService.class);
    private final Cloudinary cloudinary;

    public CloudinaryService(Cloudinary cloudinary) {
        this.cloudinary = cloudinary;
    }

    /**
     * Tải ảnh lên Cloudinary với public_id có dạng "{folder}/{uuid}" và trả về URL HTTPS.
     */
    public String uploadImage(MultipartFile file, String folder) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("File ảnh không được để trống.");
        }

        String normalizedFolder = folder == null ? "tradehub" : folder.replaceAll("^/+|/+$", "");
        String publicId = normalizedFolder + "/" + UUID.randomUUID();

        Map<?, ?> uploadResult = cloudinary.uploader().upload(
                file.getBytes(),
                ObjectUtils.asMap(
                        "public_id", publicId,
                        "resource_type", "image"
                )
        );
        return uploadResult.get("secure_url").toString();
    }

    /**
     * Xóa toàn bộ ảnh trên Cloudinary có public_id bắt đầu bằng prefix (ví dụ "tradehub/items/15/").
     */
    public void deleteByPrefix(String prefix) {
        if (prefix == null || prefix.isBlank()) {
            return;
        }
        String normalizedPrefix = prefix.replaceAll("^/+", "");
        if (!normalizedPrefix.endsWith("/")) {
            normalizedPrefix = normalizedPrefix + "/";
        }
        try {
            cloudinary.api().deleteResourcesByPrefix(normalizedPrefix, ObjectUtils.emptyMap());
        } catch (Exception ex) {
            logger.warn("Không thể xóa ảnh trên Cloudinary với prefix '{}': {}", normalizedPrefix, ex.getMessage());
        }
    }

    /**
     * Xóa một ảnh lẻ trên Cloudinary theo URL đang lưu trong Database.
     */
    public void deleteImageByUrl(String imageUrl) {
        String publicId = extractPublicId(imageUrl);
        if (publicId == null) {
            return;
        }
        try {
            cloudinary.uploader().destroy(publicId, ObjectUtils.emptyMap());
        } catch (IOException ex) {
            logger.warn("Không thể xóa ảnh trên Cloudinary ({}): {}", publicId, ex.getMessage());
        }
    }

    private String extractPublicId(String imageUrl) {
        if (imageUrl == null || !imageUrl.contains("res.cloudinary.com")) {
            return null;
        }
        int uploadIndex = imageUrl.indexOf("/upload/");
        if (uploadIndex == -1) {
            return null;
        }
        String path = imageUrl.substring(uploadIndex + "/upload/".length());
        path = path.replaceFirst("^v\\d+/", "");
        int dotIndex = path.lastIndexOf('.');
        return dotIndex > 0 ? path.substring(0, dotIndex) : path;
    }
}