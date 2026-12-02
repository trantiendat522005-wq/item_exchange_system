package com.nhomcu.exchange.backend.modules.user.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nhomcu.exchange.backend.common.ApiResponse;
import com.nhomcu.exchange.backend.modules.item.dto.UpdateListingStatusRequest;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.user.dto.AdminAccountResponse;
import com.nhomcu.exchange.backend.modules.user.dto.AdminDashboardResponse;
import com.nhomcu.exchange.backend.modules.user.dto.UpdateAccountStatusRequest;
import com.nhomcu.exchange.backend.modules.user.dto.UpdateUserRoleRequest;
import com.nhomcu.exchange.backend.modules.user.service.AdminManagementService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminManagementService adminManagementService;

    public AdminController(AdminManagementService adminManagementService) {
        this.adminManagementService = adminManagementService;
    }

    @GetMapping("/dashboard")
    public ResponseEntity<ApiResponse<AdminDashboardResponse>> getDashboard() {
        return ResponseEntity.ok(ApiResponse.success(
                adminManagementService.getDashboard(),
                "Lấy tổng quan quản trị thành công."
        ));
    }

    @GetMapping("/accounts")
    public ResponseEntity<ApiResponse<List<AdminAccountResponse>>> getAccounts() {
        return ResponseEntity.ok(ApiResponse.success(
                adminManagementService.getAccounts(),
                "Lấy danh sách tài khoản thành công."
        ));
    }

    @PatchMapping("/accounts/{accountId}/role")
    public ResponseEntity<ApiResponse<AdminAccountResponse>> updateRole(
            @PathVariable Long accountId,
            @Valid @RequestBody UpdateUserRoleRequest request,
            Authentication authentication
    ) {
        try {
            return ResponseEntity.ok(ApiResponse.success(
                    adminManagementService.updateRole(
                            accountId,
                            request.roleName(),
                            authentication.getName()
                    ),
                    "Cập nhật vai trò thành công."
            ));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(
                    ApiResponse.error(400, "Không thể cập nhật vai trò", exception.getMessage())
            );
        }
    }

    @PatchMapping("/accounts/{accountId}/status")
    public ResponseEntity<ApiResponse<AdminAccountResponse>> updateAccountStatus(
            @PathVariable Long accountId,
            @Valid @RequestBody UpdateAccountStatusRequest request,
            Authentication authentication
    ) {
        try {
            return ResponseEntity.ok(ApiResponse.success(
                    adminManagementService.updateAccountStatus(
                            accountId,
                            request.active(),
                            authentication.getName()
                    ),
                    "Cập nhật trạng thái tài khoản thành công."
            ));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(
                    ApiResponse.error(400, "Không thể cập nhật tài khoản", exception.getMessage())
            );
        }
    }

    @GetMapping("/listings")
    public ResponseEntity<ApiResponse<List<Item>>> getListings() {
        return ResponseEntity.ok(ApiResponse.success(
                adminManagementService.getListings(),
                "Lấy danh sách tin đăng thành công."
        ));
    }

    @PatchMapping("/listings/{itemId}/status")
    public ResponseEntity<ApiResponse<Item>> updateListingStatus(
            @PathVariable Long itemId,
            @Valid @RequestBody UpdateListingStatusRequest request
    ) {
        try {
            return ResponseEntity.ok(ApiResponse.success(
                    adminManagementService.updateListingStatus(itemId, request.status()),
                    "Cập nhật tin đăng thành công."
            ));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(
                    ApiResponse.error(400, "Không thể cập nhật tin đăng", exception.getMessage())
            );
        }
    }
}
