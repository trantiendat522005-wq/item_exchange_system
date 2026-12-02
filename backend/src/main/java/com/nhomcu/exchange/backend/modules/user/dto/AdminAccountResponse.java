package com.nhomcu.exchange.backend.modules.user.dto;

import java.time.LocalDateTime;

public record AdminAccountResponse(
        Long userId,
        String username,
        String fullName,
        String email,
        String roleName,
        boolean active,
        boolean online,
        LocalDateTime lastActivityAt,
        LocalDateTime createdAt
) {
}
