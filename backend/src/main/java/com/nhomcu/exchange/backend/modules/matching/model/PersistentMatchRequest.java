package com.nhomcu.exchange.backend.modules.matching.model;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "match_requests", uniqueConstraints = @UniqueConstraint(
        name = "uq_match_request_pair", columnNames = "pair_key"))
public class PersistentMatchRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "match_id")
    private Long matchId;

    @Column(name = "requester_user_id", nullable = false)
    private Long requesterUserId;

    @Column(name = "offered_item_id", nullable = false)
    private Long offeredItemId;

    @Column(name = "requested_item_id", nullable = false)
    private Long requestedItemId;

    @Column(name = "pair_key", nullable = false, unique = true, length = 50)
    private String pairKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MatchRequestStatus status = MatchRequestStatus.PENDING;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @Column(name = "conversation_id")
    private Long conversationId;

    public Long getMatchId() { return matchId; }
    public Long getRequesterUserId() { return requesterUserId; }
    public void setRequesterUserId(Long requesterUserId) { this.requesterUserId = requesterUserId; }
    public Long getOfferedItemId() { return offeredItemId; }
    public void setOfferedItemId(Long offeredItemId) { this.offeredItemId = offeredItemId; }
    public Long getRequestedItemId() { return requestedItemId; }
    public void setRequestedItemId(Long requestedItemId) { this.requestedItemId = requestedItemId; }
    public String getPairKey() { return pairKey; }
    public void setPairKey(String pairKey) { this.pairKey = pairKey; }
    public MatchRequestStatus getStatus() { return status; }
    public void setStatus(MatchRequestStatus status) { this.status = status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
    public Long getConversationId() { return conversationId; }
    public void setConversationId(Long conversationId) { this.conversationId = conversationId; }
}
