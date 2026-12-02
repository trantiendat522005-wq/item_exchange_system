package com.nhomcu.exchange.backend.modules.item.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record UpdateListingStatusRequest(
        @NotBlank @Pattern(regexp = "PENDING_APPROVAL|AVAILABLE|HIDDEN|REJECTED") String status
) {
}
