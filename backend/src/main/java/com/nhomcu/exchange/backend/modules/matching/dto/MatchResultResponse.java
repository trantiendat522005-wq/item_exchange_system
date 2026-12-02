package com.nhomcu.exchange.backend.modules.matching.dto;

public record MatchResultResponse(
    boolean matched,
    String status, // "LIKED_WAITING" hoặc "MATCHED"
    Long myOfferItemId,
    String wantedItemKeyword,
    Long targetItemId,
    Long partnerUserId,
    String partnerUsername,
    Long conversationId,
    String message
) {}