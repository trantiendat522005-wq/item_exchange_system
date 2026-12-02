package com.nhomcu.exchange.backend.modules.matching.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.nhomcu.exchange.backend.modules.matching.model.PersistentMatchRequest;

public interface PersistentMatchRequestRepository extends JpaRepository<PersistentMatchRequest, Long> {
    Optional<PersistentMatchRequest> findByPairKey(String pairKey);
    List<PersistentMatchRequest> findByRequesterUserIdOrderByCreatedAtDesc(Long requesterUserId);
    List<PersistentMatchRequest> findByOfferedItemIdInOrRequestedItemIdInOrderByCreatedAtDesc(
            List<Long> offeredItemIds, List<Long> requestedItemIds);
}
