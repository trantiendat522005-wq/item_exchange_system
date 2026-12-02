package com.nhomcu.exchange.backend.modules.matching.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record MatchSwipeRequest(
    Long myOfferItemId,
    String wantedItemKeyword,
    @NotNull(message = "Vui lòng chọn món đồ bạn muốn trao đổi") Long targetItemId,
    @Pattern(regexp = "(?i)LIKE|PASS", message = "Thao tác phải là LIKE hoặc PASS")
    String direction
) {
    @AssertTrue(message = "Vui lòng chọn offer có sẵn, nhập món đồ cần tìm, hoặc chọn cả hai")
    public boolean isValidSelection() {
        boolean hasOffer = myOfferItemId != null;
        boolean hasWanted = wantedItemKeyword != null && !wantedItemKeyword.trim().isEmpty();
        return hasOffer || hasWanted;
    }
}