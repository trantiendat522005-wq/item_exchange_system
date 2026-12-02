package com.nhomcu.exchange.backend.modules.deal.model;

import java.io.Serializable;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class ExchangeOfferItemId implements Serializable {

    @Column(name = "deal_id")
    private Long dealId;

    @Column(name = "offered_item_id")
    private Long offeredItemId;

    public ExchangeOfferItemId() {
    }

    public ExchangeOfferItemId(Long dealId, Long offeredItemId) {
        this.dealId = dealId;
        this.offeredItemId = offeredItemId;
    }

    public Long getDealId() { return dealId; }
    public Long getOfferedItemId() { return offeredItemId; }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof ExchangeOfferItemId that)) return false;
        return Objects.equals(dealId, that.dealId)
                && Objects.equals(offeredItemId, that.offeredItemId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(dealId, offeredItemId);
    }
}
