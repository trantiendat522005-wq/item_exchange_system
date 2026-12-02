package com.nhomcu.exchange.backend.modules.matching.dto;

import java.math.BigDecimal;

public record MatchCandidateResponse(
    Long itemId,
    Long ownerId,
    String ownerUsername,
    String ownerFullName,
    String title,
    Integer categoryId,
    String thumbnailUrl,
    String description,
    String exchangePreference,
    BigDecimal estimatedValue,
    String conditionStatus,
    String tradeMethod,
    String district,
    String city,
    boolean wantedMatchesPartnerOffer,   // Chiều 1: Món bạn cần tìm khớp offer của đối phương
    boolean partnerWantedMatchesMyOffer, // Chiều 2: Món đối phương cần tìm khớp offer của bạn
    boolean myOfferWantsCandidate,
    boolean canRequestExchange
) {}