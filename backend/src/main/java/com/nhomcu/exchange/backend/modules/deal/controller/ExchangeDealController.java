package com.nhomcu.exchange.backend.modules.deal.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nhomcu.exchange.backend.common.ApiResponse;
import com.nhomcu.exchange.backend.modules.deal.dto.CreateDealRequest;
import com.nhomcu.exchange.backend.modules.deal.dto.DealResponse;
import com.nhomcu.exchange.backend.modules.deal.service.ExchangeDealService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/deals")
public class ExchangeDealController {

    private final ExchangeDealService dealService;

    public ExchangeDealController(ExchangeDealService dealService) {
        this.dealService = dealService;
    }

    /** Liệt kê các yêu cầu trao đổi liên quan đến người dùng hiện tại. */
    @GetMapping
    public ResponseEntity<ApiResponse<List<DealResponse>>> list(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success(
                dealService.findForUser(authentication.getName()), "Lấy yêu cầu trao đổi thành công."));
    }

    /** Tạo yêu cầu trao đổi từ hai món đồ do người dùng lựa chọn. */
    @PostMapping
    public ResponseEntity<?> create(
            @Valid @RequestBody CreateDealRequest request,
            Authentication authentication) {
        try {
            return ResponseEntity.ok(ApiResponse.success(
                    dealService.create(authentication.getName(), request), "Đã gửi yêu cầu trao đổi."));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(
                    ApiResponse.error(400, "Không thể gửi yêu cầu trao đổi", exception.getMessage()));
        }
    }

    /** Chấp nhận yêu cầu và chuyển trạng thái trao đổi sang hợp lệ để thực hiện. */
    @PostMapping("/{dealId}/accept")
    public ResponseEntity<?> accept(@PathVariable Long dealId, Authentication authentication) {
        try {
            return ResponseEntity.ok(ApiResponse.success(
                    dealService.accept(authentication.getName(), dealId), "Đã chấp nhận yêu cầu trao đổi."));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(
                    ApiResponse.error(400, "Không thể chấp nhận yêu cầu", exception.getMessage()));
        }
    }

    /** Từ chối yêu cầu trao đổi do người dùng nhận. */
    @PostMapping("/{dealId}/reject")
    public ResponseEntity<?> reject(@PathVariable Long dealId, Authentication authentication) {
        try {
            return ResponseEntity.ok(ApiResponse.success(
                    dealService.reject(authentication.getName(), dealId), "Đã từ chối yêu cầu trao đổi."));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(
                    ApiResponse.error(400, "Không thể từ chối yêu cầu", exception.getMessage()));
        }
    }
}
