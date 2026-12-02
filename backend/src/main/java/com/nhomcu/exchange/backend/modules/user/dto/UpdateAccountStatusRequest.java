package com.nhomcu.exchange.backend.modules.user.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateAccountStatusRequest(@NotNull Boolean active) {
}
