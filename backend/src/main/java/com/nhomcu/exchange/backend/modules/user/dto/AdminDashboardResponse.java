package com.nhomcu.exchange.backend.modules.user.dto;

public record AdminDashboardResponse(
        long accountCount,
        long onlineAccountCount,
        long adminCount,
        long listingCount,
        long availableListingCount,
        long pendingReviewCount
) {
}
