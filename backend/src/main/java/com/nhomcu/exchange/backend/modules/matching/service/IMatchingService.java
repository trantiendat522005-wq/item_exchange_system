package com.nhomcu.exchange.backend.modules.matching.service;

import java.util.List;

import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchCandidateResponse;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchResultResponse;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchSwipeRequest;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchingQueryRequest;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchingRequest;

public interface IMatchingService {
    List<Item> findMatchedItems(Long currentUserId, MatchingRequest request);
    List<MatchCandidateResponse> findCandidates(String currentUsername, MatchingQueryRequest query);
    MatchResultResponse swipe(String currentUsername, MatchSwipeRequest request);
}