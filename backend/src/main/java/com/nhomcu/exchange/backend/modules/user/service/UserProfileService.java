package com.nhomcu.exchange.backend.modules.user.service;

import java.time.LocalDateTime;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.nhomcu.exchange.backend.modules.user.dto.UpdateUserProfileRequest;
import com.nhomcu.exchange.backend.modules.user.dto.UserProfileResponse;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;

@Service
public class UserProfileService {

    private final UserRepository userRepository;
    private final ProfileMediaService profileMediaService;

    public UserProfileService(UserRepository userRepository, ProfileMediaService profileMediaService) {
        this.userRepository = userRepository;
        this.profileMediaService = profileMediaService;
    }

    /** Trả về dữ liệu hồ sơ công khai và quyền vai trò của tài khoản. */
    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(String username) {
        return toResponse(findUser(username));
    }

    /** Cập nhật thời điểm hoạt động gần nhất nếu tài khoản đang hoạt động. */
    @Transactional
    public void recordActivity(String username) {
        User user = findUser(username);
        if (Boolean.TRUE.equals(user.getIsActive())) {
            user.setLastActivityAt(LocalDateTime.now());
            userRepository.save(user);
        }
    }

    /** Cập nhật thông tin hồ sơ sau khi kiểm tra email và số điện thoại chưa trùng. */
    @Transactional
    public UserProfileResponse updateProfile(String username, UpdateUserProfileRequest request) {
        User user = findUser(username);
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailAndIdNot(email, user.getId())) {
            throw new IllegalArgumentException("Email này đã được tài khoản khác sử dụng.");
        }

        String phoneNumber = blankToNull(request.phoneNumber());
        if (phoneNumber != null && userRepository.existsByPhoneNumberAndIdNot(phoneNumber, user.getId())) {
            throw new IllegalArgumentException("Số điện thoại này đã được tài khoản khác sử dụng.");
        }

        user.setFullName(request.fullName().trim());
        user.setEmail(email);
        user.setPhoneNumber(phoneNumber);
        user.setBio(blankToNull(request.bio()));
        user.setAddress(blankToNull(request.address()));
        user.setDistrict(blankToNull(request.district()));
        user.setCity(blankToNull(request.city()));
        user.setUpdatedAt(LocalDateTime.now());
        return toResponse(userRepository.save(user));
    }

    /** Lưu ảnh đại diện hoặc ảnh bìa và thay thế URL cũ trong hồ sơ. */
    @Transactional
    public UserProfileResponse updateImage(String username, String imageKind, MultipartFile image) {
        User user = findUser(username);
        boolean avatar = "avatar".equals(imageKind);
        String previousImage = avatar ? user.getAvatarUrl() : user.getCoverImageUrl();
        String imageUrl = profileMediaService.storeProfileImage(user.getId(), imageKind, image);
        if (avatar) {
            user.setAvatarUrl(imageUrl);
        } else {
            user.setCoverImageUrl(imageUrl);
        }
        user.setUpdatedAt(LocalDateTime.now());
        User savedUser = userRepository.save(user);
        profileMediaService.deleteLocalImage(previousImage);
        return toResponse(savedUser);
    }

    private User findUser(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản hiện tại."));
    }

    private String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private UserProfileResponse toResponse(User user) {
        return new UserProfileResponse(
                user.getId(),
                user.getUsername(),
                user.getFullName(),
                user.getEmail(),
                user.getPhoneNumber(),
                user.getBio(),
                user.getAddress(),
                user.getDistrict(),
                user.getCity(),
                user.getAvatarUrl(),
                user.getCoverImageUrl(),
                user.getRole() != null ? user.getRole().getRoleName() : "ROLE_USER",
                Boolean.TRUE.equals(user.getIsActive())
        );
    }
}
