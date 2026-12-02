package com.nhomcu.exchange.backend.modules.deal.model;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "exchange_offer_items")
public class ExchangeOfferItem {

    @EmbeddedId
    private ExchangeOfferItemId id;

    public ExchangeOfferItem() {
    }

    public ExchangeOfferItem(Long dealId, Long offeredItemId) {
        this.id = new ExchangeOfferItemId(dealId, offeredItemId);
    }

    public ExchangeOfferItemId getId() { return id; }
    public Long getDealId() { return id == null ? null : id.getDealId(); }
    public Long getOfferedItemId() { return id == null ? null : id.getOfferedItemId(); }
}
