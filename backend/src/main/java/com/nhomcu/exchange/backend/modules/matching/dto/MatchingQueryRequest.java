package com.nhomcu.exchange.backend.modules.matching.dto;

import jakarta.validation.constraints.AssertTrue;

public record MatchingQueryRequest(
    Long myOfferItemId,      // Mục 1: Offer có sẵn của người dùng
    String wantedItemKeyword, // Mục 2: Món đồ cần tìm của người dùng
    String district,
    String city
) {
    @AssertTrue(message = "Hãy chọn ít nhất 1 trong 2 mục (Offer có sẵn hoặc Món đồ cần tìm), hoặc chọn cả 2")
    public boolean isValidSelection() {
        boolean hasOffer = myOfferItemId != null;
        boolean hasWanted = wantedItemKeyword != null && !wantedItemKeyword.trim().isEmpty();
        return hasOffer || hasWanted;
    }

    public MatchingQueryRequest(Long myOfferItemId, String wantedItemKeyword) {
        this(myOfferItemId, wantedItemKeyword, null, null);
    }
}