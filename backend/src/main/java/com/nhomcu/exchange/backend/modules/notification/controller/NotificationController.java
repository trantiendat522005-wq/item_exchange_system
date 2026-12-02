package com.nhomcu.exchange.backend.modules.notification.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nhomcu.exchange.backend.common.ApiResponse;
import com.nhomcu.exchange.backend.modules.notification.model.Notification;
import com.nhomcu.exchange.backend.modules.notification.service.NotificationService;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    /** Lấy tất cả thông báo thuộc người dùng đang đăng nhập. */
    @GetMapping
    public ResponseEntity<ApiResponse<List<Notification>>> list(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success(
                notificationService.findForUser(authentication.getName()), "Lấy thông báo thành công."));
    }

    /** Đánh dấu một thông báo đã được người dùng đọc. */
    @PostMapping("/{notificationId}/read")
    public ResponseEntity<ApiResponse<Notification>> markRead(
            @PathVariable Long notificationId,
            Authentication authentication) {
        try {
            return ResponseEntity.ok(ApiResponse.success(
                    notificationService.markRead(authentication.getName(), notificationId),
                    "Đã đánh dấu thông báo đã đọc."));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(
                    ApiResponse.error(400, "Không thể cập nhật thông báo", exception.getMessage()));
        }
    }
}
