package com.nhomcu.exchange.backend.modules.deal.dto;

import java.time.LocalDateTime;

public record DealResponse(
        Long dealId,
        String status,
        Long requesterId,
        String requesterUsername,
        String requesterName,
        Long receiverId,
        String receiverUsername,
        String receiverName,
        Long offeredItemId,
        String offeredItemTitle,
        Long targetItemId,
        String targetItemTitle,
        Long conversationId,
        boolean initiatedByMe,
        LocalDateTime createdAt
) {
}
