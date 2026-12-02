package com.nhomcu.exchange.backend.modules.deal.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.nhomcu.exchange.backend.modules.deal.model.ExchangeDeal;

public interface ExchangeDealRepository extends JpaRepository<ExchangeDeal, Long> {

    List<ExchangeDeal> findByRequesterIdOrReceiverIdOrderByCreatedAtDesc(Long requesterId, Long receiverId);

    Optional<ExchangeDeal> findFirstByRequesterIdAndTargetItemIdAndStatus(
            Long requesterId, Long targetItemId, String status);
}
