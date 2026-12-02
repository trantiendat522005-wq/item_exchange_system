package com.nhomcu.exchange.backend.modules.matching.dto;

import com.nhomcu.exchange.backend.modules.matching.model.MatchRequestStatus;

public record MatchRequestResponse(
        Long matchId,
        MatchRequestStatus status,
        boolean initiatedByMe,
        String otherUsername,
        MatchItemSummary offeredItem,
        MatchItemSummary targetItem,
        Long conversationId
) {
    public record MatchItemSummary(Long itemId, String title) {}
}
