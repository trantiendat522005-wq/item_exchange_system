package com.nhomcu.exchange.backend.modules.deal.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.nhomcu.exchange.backend.modules.deal.model.ExchangeOfferItem;
import com.nhomcu.exchange.backend.modules.deal.model.ExchangeOfferItemId;

public interface ExchangeOfferItemRepository extends JpaRepository<ExchangeOfferItem, ExchangeOfferItemId> {

    @Query("select offer from ExchangeOfferItem offer where offer.id.dealId = :dealId")
    Optional<ExchangeOfferItem> findFirstByDealId(@Param("dealId") Long dealId);
}
