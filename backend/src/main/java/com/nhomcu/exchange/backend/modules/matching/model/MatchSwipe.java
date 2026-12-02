package com.nhomcu.exchange.backend.modules.matching.model;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(
        name = "matching_swipes",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_matching_swiper_target",
                columnNames = {"swiper_user_id", "target_item_id"}
        )
)
public class MatchSwipe {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "swipe_id")
    private Long swipeId;

    @Column(name = "swiper_user_id", nullable = false)
    private Long swiperUserId;

    @Column(name = "target_item_id", nullable = false)
    private Long targetItemId;

    @Column(name = "offered_item_id")
    private Long offeredItemId;

    @Column(name = "wanted_item_keyword", length = 500)
    private String wantedItemKeyword;

    @Column(name = "direction", nullable = false, length = 10)
    private String direction;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    public Long getSwipeId() {
        return swipeId;
    }

    public Long getSwiperUserId() {
        return swiperUserId;
    }

    public void setSwiperUserId(Long swiperUserId) {
        this.swiperUserId = swiperUserId;
    }

    public Long getTargetItemId() {
        return targetItemId;
    }

    public void setTargetItemId(Long targetItemId) {
        this.targetItemId = targetItemId;
    }

    public Long getOfferedItemId() {
        return offeredItemId;
    }

    public void setOfferedItemId(Long offeredItemId) {
        this.offeredItemId = offeredItemId;
    }

    public String getWantedItemKeyword() {
        return wantedItemKeyword;
    }

    public void setWantedItemKeyword(String wantedItemKeyword) {
        this.wantedItemKeyword = wantedItemKeyword;
    }

    public String getDirection() {
        return direction;
    }

    public void setDirection(String direction) {
        this.direction = direction;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
