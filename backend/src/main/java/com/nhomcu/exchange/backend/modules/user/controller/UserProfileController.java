package com.nhomcu.exchange.backend.modules.user.controller;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.multipart.MultipartFile;

import com.nhomcu.exchange.backend.common.ApiResponse;
import com.nhomcu.exchange.backend.modules.user.dto.UpdateUserProfileRequest;
import com.nhomcu.exchange.backend.modules.user.dto.UserProfileResponse;
import com.nhomcu.exchange.backend.modules.user.service.UserProfileService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/users/me")
public class UserProfileController {

    private final UserProfileService userProfileService;

    public UserProfileController(UserProfileService userProfileService) {
        this.userProfileService = userProfileService;
    }

    /** Trả về hồ sơ của tài khoản đang đăng nhập. */
    @GetMapping
    public ResponseEntity<ApiResponse<UserProfileResponse>> getProfile(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success(
                userProfileService.getProfile(authentication.getName()),
                "Lấy hồ sơ thành công."
        ));
    }

    /** Cập nhật dấu thời gian hoạt động cuối để phục vụ trạng thái trực tuyến. */
    @PostMapping("/activity")
    public ResponseEntity<ApiResponse<Void>> recordActivity(Authentication authentication) {
        userProfileService.recordActivity(authentication.getName());
        return ResponseEntity.ok(ApiResponse.success(null, "Đã cập nhật trạng thái hoạt động."));
    }

    /** Cập nhật thông tin cá nhân sau khi kiểm tra các ràng buộc duy nhất. */
    @PutMapping
    public ResponseEntity<ApiResponse<UserProfileResponse>> updateProfile(
            @Valid @RequestBody UpdateUserProfileRequest request,
            Authentication authentication
    ) {
        try {
            return ResponseEntity.ok(ApiResponse.success(
                    userProfileService.updateProfile(authentication.getName(), request),
                    "Cập nhật hồ sơ thành công."
            ));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(
                    ApiResponse.error(400, "Không thể cập nhật hồ sơ", exception.getMessage())
            );
        }
    }

    /** Tải ảnh đại diện và thay thế ảnh hiện tại của tài khoản. */
    @PostMapping(value = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<UserProfileResponse>> uploadAvatar(
            @RequestParam("file") MultipartFile file,
            Authentication authentication
    ) {
        return upload("avatar", file, authentication);
    }

    /** Tải ảnh bìa và thay thế ảnh hiện tại của tài khoản. */
    @PostMapping(value = "/cover", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<UserProfileResponse>> uploadCover(
            @RequestParam("file") MultipartFile file,
            Authentication authentication
    ) {
        return upload("cover", file, authentication);
    }

    private ResponseEntity<ApiResponse<UserProfileResponse>> upload(
            String imageKind,
            MultipartFile file,
            Authentication authentication
    ) {
        try {
            return ResponseEntity.ok(ApiResponse.success(
                    userProfileService.updateImage(authentication.getName(), imageKind, file),
                    imageKind.equals("avatar")
                            ? "Cập nhật ảnh đại diện thành công."
                            : "Cập nhật ảnh bìa thành công."
            ));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(
                    ApiResponse.error(400, "Không thể tải ảnh lên", exception.getMessage())
            );
        }
    }
}
