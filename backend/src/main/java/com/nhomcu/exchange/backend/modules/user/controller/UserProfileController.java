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

    @GetMapping
    public ResponseEntity<ApiResponse<UserProfileResponse>> getProfile(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success(
                userProfileService.getProfile(authentication.getName()),
                "Lấy hồ sơ thành công."
        ));
    }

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

    @PostMapping(value = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<UserProfileResponse>> uploadAvatar(
            @RequestParam("file") MultipartFile file,
            Authentication authentication
    ) {
        return upload("avatar", file, authentication);
    }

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
