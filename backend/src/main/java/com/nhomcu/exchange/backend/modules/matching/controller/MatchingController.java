package com.nhomcu.exchange.backend.modules.matching.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nhomcu.exchange.backend.common.ApiResponse;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchCandidateResponse;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchResultResponse;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchSwipeRequest;
import com.nhomcu.exchange.backend.modules.matching.dto.CreateMatchRequest;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchingQueryRequest;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchingRequest;
import com.nhomcu.exchange.backend.modules.matching.dto.MatchingResponse;
import com.nhomcu.exchange.backend.modules.matching.service.IMatchingService;
import com.nhomcu.exchange.backend.modules.matching.service.MatchRequestService;
import com.nhomcu.exchange.backend.modules.matching.model.PersistentMatchRequest;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/matching")
@CrossOrigin(origins = "*") // [THÊM] Cho phép gọi từ frontend
public class MatchingController {

    private final IMatchingService matchingService;
    private final MatchRequestService matchRequestService;
    private final UserRepository userRepository;

    public MatchingController(
            IMatchingService matchingService,
            MatchRequestService matchRequestService,
            UserRepository userRepository) {
        this.matchingService = matchingService;
        this.matchRequestService = matchRequestService;
        this.userRepository = userRepository;
    }

    /** Gợi ý món đồ có thể trao đổi với món offered item hiện tại. */
    @GetMapping("/suggestions")
    public ResponseEntity<?> suggestions(
            @RequestParam Long offeredItemId,
            Authentication authentication) {
        try {
            return ResponseEntity.ok(ApiResponse.success(
                    matchRequestService.suggestions(authentication.getName(), offeredItemId),
                    "Lấy gợi ý matching thành công."));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, "Không thể lấy gợi ý", ex.getMessage()));
        }
    }

    /** Tạo yêu cầu ghép cặp trao đổi giữa hai người dùng. */
    @PostMapping("/requests")
    public ResponseEntity<?> createRequest(
            @Valid @RequestBody CreateMatchRequest request,
            Authentication authentication) {
        try {
            PersistentMatchRequest saved = matchRequestService.create(authentication.getName(), request);
            return ResponseEntity.ok(ApiResponse.success(saved, "Đã gửi yêu cầu trao đổi."));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, "Không thể gửi yêu cầu", ex.getMessage()));
        }
    }

    /** Lấy các yêu cầu matching mà người dùng đã gửi hoặc đã nhận. */
    @GetMapping("/requests")
    public ResponseEntity<?> getRequests(Authentication authentication) {
        try {
            return ResponseEntity.ok(ApiResponse.success(
                    matchRequestService.requests(authentication.getName()), "Lấy yêu cầu matching thành công."));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, "Không thể lấy yêu cầu", ex.getMessage()));
        }
    }

    /** Chấp nhận yêu cầu matching và mở cơ hội tạo hội thoại trao đổi. */
    @PostMapping("/requests/{matchId}/accept")
    public ResponseEntity<?> acceptRequest(@PathVariable Long matchId, Authentication authentication) {
        try {
            return ResponseEntity.ok(ApiResponse.success(
                    matchRequestService.accept(authentication.getName(), matchId), "Đã chấp nhận yêu cầu trao đổi."));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, "Không thể chấp nhận", ex.getMessage()));
        }
    }

    /** Từ chối yêu cầu matching. */
    @PostMapping("/requests/{matchId}/reject")
    public ResponseEntity<?> rejectRequest(@PathVariable Long matchId, Authentication authentication) {
        try {
            return ResponseEntity.ok(ApiResponse.success(
                    matchRequestService.reject(authentication.getName(), matchId), "Đã từ chối yêu cầu trao đổi."));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, "Không thể từ chối", ex.getMessage()));
        }
    }

    // [GIỮ NGUYÊN] Endpoint tìm kiếm theo bộ lọc cũ
    /** Tìm món đồ phù hợp theo tiêu chí matching truyền vào. */
    @PostMapping("/search")
    public ResponseEntity<MatchingResponse> getMatchedItems(Authentication authentication, @RequestBody MatchingRequest request) {
        String username = authentication.getName();
        User currentUser = userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy người dùng"));

        List<Item> matchedItems = matchingService.findMatchedItems(currentUser.getId(), request);

        if (matchedItems.isEmpty()) {
            return ResponseEntity.ok(new MatchingResponse("Không tìm thấy món đồ nào phù hợp với bộ lọc yêu cầu!", List.of()));
        }

        return ResponseEntity.ok(new MatchingResponse("Tìm thấy " + matchedItems.size() + " món đồ phù hợp!", matchedItems));
    }

    // [THÊM] Lọc ứng viên theo 2 mục (Offer có sẵn và/hoặc Món cần tìm) theo 2 chiều
    @PostMapping("/candidates")
    public ResponseEntity<ApiResponse<List<MatchCandidateResponse>>> candidates(
            @Valid @RequestBody MatchingQueryRequest query,
            Authentication authentication
    ) {
        try {
            if (authentication == null || !authentication.isAuthenticated()) {
                return ResponseEntity.status(401).body(
                        ApiResponse.error(401, "Chưa đăng nhập", "Vui lòng đăng nhập để sử dụng matching.")
                );
            }
            List<MatchCandidateResponse> list = matchingService.findCandidates(authentication.getName(), query);
            return ResponseEntity.ok(ApiResponse.success(list, "Lấy danh sách matching thành công!"));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(
                    ApiResponse.error(400, "Không thể lọc danh sách matching", ex.getMessage())
            );
        }
    }

    // [THÊM] Xử lý bấm Thích & Match để chuyển sang phòng tin nhắn
    @PostMapping("/swipe")
    public ResponseEntity<ApiResponse<MatchResultResponse>> swipe(
            @Valid @RequestBody MatchSwipeRequest request,
            Authentication authentication
    ) {
        try {
            if (authentication == null || !authentication.isAuthenticated()) {
                return ResponseEntity.status(401).body(
                        ApiResponse.error(401, "Chưa đăng nhập", "Vui lòng đăng nhập để matching.")
                );
            }
            MatchResultResponse result = matchingService.swipe(authentication.getName(), request);
            return ResponseEntity.ok(ApiResponse.success(result, result.message()));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(
                    ApiResponse.error(400, "Matching thất bại", ex.getMessage())
            );
        }
    }
}
