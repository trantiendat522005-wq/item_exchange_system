package com.nhomcu.exchange.backend.modules.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record UpdateUserRoleRequest(
        @NotBlank @Pattern(regexp = "ROLE_ADMIN|ROLE_MODERATOR|ROLE_USER") String roleName
) {
}
