package com.nhomcu.exchange.backend.modules.matching.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.nhomcu.exchange.backend.modules.matching.model.MatchSwipe;

public interface MatchSwipeRepository extends JpaRepository<MatchSwipe, Long> {

    List<MatchSwipe> findBySwiperUserId(Long swiperUserId);

    Optional<MatchSwipe> findBySwiperUserIdAndTargetItemId(Long swiperUserId, Long targetItemId);

    boolean existsBySwiperUserIdAndTargetItemIdAndOfferedItemIdAndDirection(
            Long swiperUserId,
            Long targetItemId,
            Long offeredItemId,
            String direction
    );
}
