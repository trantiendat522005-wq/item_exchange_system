package com.nhomcu.exchange.backend.modules.chat.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record StartConversationRequest(
        @NotNull @Positive Long targetItemId) {
}
