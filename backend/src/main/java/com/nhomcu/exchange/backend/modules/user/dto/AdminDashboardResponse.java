package com.nhomcu.exchange.backend.modules.user.dto;

public record AdminDashboardResponse(
        long accountCount,
        long activeAccountCount,
        long adminCount,
        long listingCount,
        long availableListingCount,
        long pendingReviewCount
) {
}
