package com.nhomcu.exchange.backend.modules.user.dto;

public record UserProfileResponse(
        Long userId,
        String username,
        String fullName,
        String email,
        String phoneNumber,
        String bio,
        String address,
        String district,
        String city,
        String avatarUrl,
        String coverImageUrl,
        String roleName,
        boolean active
) {
}
