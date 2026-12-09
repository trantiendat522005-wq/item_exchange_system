package com.nhomcu.exchange.backend.modules.user.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nhomcu.exchange.backend.common.ApiResponse;
import com.nhomcu.exchange.backend.modules.user.dto.ForgotPasswordRequest;
import com.nhomcu.exchange.backend.modules.user.dto.LoginRequest;
import com.nhomcu.exchange.backend.modules.user.dto.RegisterRequest;
import com.nhomcu.exchange.backend.modules.user.dto.ResetPasswordRequest;
import com.nhomcu.exchange.backend.modules.user.service.PasswordResetEmailService;
import com.nhomcu.exchange.backend.modules.user.service.UserService;

import jakarta.validation.Valid;

/**
 * Controller chịu trách nhiệm tiếp nhận các yêu cầu HTTP liên quan đến Xác thực (Đăng ký, Đăng nhập).
 */
@RestController
@RequestMapping("/api/auth")


public class AuthController {

    private final UserService userService;

    public AuthController(UserService userService) {
        this.userService = userService;
    }

    /**
     * API Endpoint nhận yêu cầu đăng ký tài khoản mới.
     * Đường dẫn: POST http://localhost:8080/api/auth/register
     */
    @PostMapping("/register")
    public ResponseEntity<ApiResponse<String>> registerNewAccount(@Valid @RequestBody RegisterRequest request) {
        try {
            String executionResult = userService.registerNewUserAccount(request);
            return ResponseEntity.ok(ApiResponse.success(executionResult, "Tạo tài khoản thành công!"));
        } catch (Exception exception) {
            return ResponseEntity.badRequest().body(
                ApiResponse.error(400, "Đăng ký thất bại", exception.getMessage())
            );
        }
    }

    /**
     * API Endpoint xử lý đăng nhập và cấp phát JWT Token.
     * Đường dẫn: POST http://localhost:8080/api/auth/login
     */
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<String>> authenticateUser(@Valid @RequestBody LoginRequest request) {
        try {
            // Gọi Service xử lý xác thực và trả về JWT Token
            String jwtToken = userService.loginUser(request);
            
            return ResponseEntity.ok(ApiResponse.success(jwtToken, "Đăng nhập thành công!"));
        } catch (Exception exception) {
            // Sử dụng thông báo chung để chống rò rỉ thông tin (User Enumeration protection)
            return ResponseEntity.badRequest().body(
                ApiResponse.error(400, "Đăng nhập thất bại", "Tên đăng nhập hoặc mật khẩu không chính xác!")
            );
        }
    }

    /** Gửi mã đặt lại mật khẩu nếu tài khoản tồn tại, đồng thời che giấu sự tồn tại của email. */
    @PostMapping("/forgot-password")
    public ResponseEntity<ApiResponse<String>> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request) {
        try {
            userService.requestPasswordReset(request.email());
        } catch (PasswordResetEmailService.ConfigurationException exception) {
            return ResponseEntity.status(503).body(ApiResponse.error(
                    503,
                    "Không thể gửi email",
                    "Dịch vụ gửi email chưa được cấu hình SMTP."));
        } catch (PasswordResetEmailService.DeliveryException exception) {
            return ResponseEntity.status(503).body(ApiResponse.error(
                    503,
                    "Không thể gửi email",
                    "Không thể gửi email đặt lại mật khẩu lúc này. Vui lòng thử lại sau."));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Nếu địa chỉ email đã đăng ký, yêu cầu đặt lại đã được tiếp nhận.",
                "Yêu cầu đã được tiếp nhận."));
    }

    /** Xác thực mã reset còn hiệu lực và cập nhật mật khẩu tài khoản. */
    @PostMapping("/reset-password")
    public ResponseEntity<ApiResponse<String>> resetPassword(
            @Valid @RequestBody ResetPasswordRequest request) {
        try {
            userService.resetPassword(request);
            return ResponseEntity.ok(ApiResponse.success("Mật khẩu đã được cập nhật.", "Đặt lại mật khẩu thành công."));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, "Không thể đặt lại mật khẩu", ex.getMessage()));
        }
    }
   @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("UP");
    }
}
