package com.nhomcu.exchange.backend.modules.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateUserProfileRequest(
        @NotBlank @Size(max = 100) String fullName,
        @NotBlank @Email @Size(max = 100) String email,
        @Size(max = 15) String phoneNumber,
        @Size(max = 1000) String bio,
        @Size(max = 255) String address,
        @Size(max = 100) String district,
        @Size(max = 100) String city
) {
}
