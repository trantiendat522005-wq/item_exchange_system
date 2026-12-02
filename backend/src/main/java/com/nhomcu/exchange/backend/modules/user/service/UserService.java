package com.nhomcu.exchange.backend.modules.user.service;

import java.util.Optional;
import java.security.SecureRandom;
import java.time.LocalDateTime;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nhomcu.exchange.backend.modules.user.dto.LoginRequest;
import com.nhomcu.exchange.backend.modules.user.dto.RegisterRequest;
import com.nhomcu.exchange.backend.modules.user.dto.ResetPasswordRequest;
import com.nhomcu.exchange.backend.modules.user.model.Role;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.RoleRepository;
import com.nhomcu.exchange.backend.modules.user.repository.PasswordResetCodeRepository;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;
import com.nhomcu.exchange.backend.modules.user.model.PasswordResetCode;
import com.nhomcu.exchange.backend.security.JwtTokenUtils;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenUtils jwtTokenUtils;
    private final RoleRepository roleRepository;
    private final PasswordResetEmailService passwordResetEmailService;
    private final PasswordResetCodeRepository passwordResetCodeRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    public UserService(UserRepository userRepository, 
                       PasswordEncoder passwordEncoder, 
                       JwtTokenUtils jwtTokenUtils,
                       RoleRepository roleRepository,
                       PasswordResetEmailService passwordResetEmailService,
                       PasswordResetCodeRepository passwordResetCodeRepository) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenUtils = jwtTokenUtils;
        this.roleRepository = roleRepository;
        this.passwordResetEmailService = passwordResetEmailService;
        this.passwordResetCodeRepository = passwordResetCodeRepository;
    }

    /**
     * Xử lý Đăng ký tài khoản mới với thông báo trung tính (bảo mật).
     */
    public String registerNewUserAccount(RegisterRequest request) {
        // Kiểm tra trùng lặp nhưng trả về thông báo chung chung, không chỉ đích danh username đã có
        if (userRepository.existsByUsername(request.getUsername())) {
            throw new RuntimeException("Thông tin tài khoản không khả dụng hoặc đã được sử dụng. Vui lòng thử lại!");
        }

        // Mã hóa mật khẩu bảo mật
        String secureHashedPassword = passwordEncoder.encode(request.getPassword());

        // Khởi tạo đối tượng User mới
        User newUser = new User(
            request.getUsername(),
            secureHashedPassword,
            request.getEmail(),
            request.getFullName()
        );
        Role userRole = roleRepository.findByRoleName("ROLE_USER")
                .orElseThrow(() -> new IllegalStateException("Chưa cấu hình vai trò ROLE_USER."));
        newUser.setRole(userRole);

        // Lưu vào Database
        userRepository.save(newUser);

        return "Đăng ký thành công tài khoản cho người dùng: " + request.getFullName();
    }

    /**
     * Xử lý Đăng nhập khớp với tên gọi loginUser trong AuthController.
     */
    public String loginUser(LoginRequest request) {
        String identifier = request.getUsername();
        Optional<User> optionalUser = userRepository.findByUsername(identifier);
        if (optionalUser.isEmpty()) {
            optionalUser = userRepository.findByEmailIgnoreCase(normalizedEmail(identifier));
        }
        
        if (optionalUser.isEmpty()) {
            throw new RuntimeException("Tên đăng nhập hoặc mật khẩu không chính xác!");
        }

        User user = optionalUser.get();
        if (!Boolean.TRUE.equals(user.getIsActive())) {
            throw new RuntimeException("Tài khoản đã bị vô hiệu hóa. Vui lòng liên hệ quản trị viên.");
        }

        boolean isPasswordMatch = passwordEncoder.matches(request.getPassword(), user.getPassword());
        
        if (!isPasswordMatch) {
            throw new RuntimeException("Tên đăng nhập hoặc mật khẩu không chính xác!");
        }

        return jwtTokenUtils.generateToken(user.getUsername());
    }

    /** Tạo mã đặt lại có thời hạn và mã hóa trước khi lưu vào cơ sở dữ liệu. */
    public void requestPasswordReset(String email) {
        if (!passwordResetEmailService.isConfigured()) {
            throw new PasswordResetEmailService.ConfigurationException();
        }
        userRepository.findByEmailIgnoreCase(normalizedEmail(email)).ifPresent(user -> {
            String code = String.format("%06d", secureRandom.nextInt(1_000_000));
            String normalizedUserEmail = normalizedEmail(user.getEmail());
            passwordResetEmailService.sendPasswordReset(user.getEmail(), code);
            PasswordResetCode saved = passwordResetCodeRepository
                    .findByEmail(normalizedUserEmail)
                    .orElse(new PasswordResetCode());
            saved.setEmail(normalizedUserEmail);
            saved.setCodeHash(passwordEncoder.encode(code));
            saved.setExpiresAt(LocalDateTime.now().plusMinutes(15));
            saved.setUsed(false);
            passwordResetCodeRepository.save(saved);
        });
    }

    /** Xác minh mã đặt lại còn hiệu lực và thay mật khẩu bằng mã băm mới. */
    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new IllegalArgumentException("Mật khẩu xác nhận không khớp.");
        }
        String email = normalizedEmail(request.email());
        PasswordResetCode savedCode = passwordResetCodeRepository
                .findByEmailAndUsedFalse(email)
                .orElse(null);
        if (savedCode == null
                || LocalDateTime.now().isAfter(savedCode.getExpiresAt())
                || !passwordEncoder.matches(request.code(), savedCode.getCodeHash())) {
            throw new IllegalArgumentException("Mã xác nhận không hợp lệ hoặc đã hết hạn.");
        }
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new IllegalArgumentException("Mã đặt lại mật khẩu không hợp lệ hoặc đã hết hạn."));
        user.setPassword(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
        savedCode.setUsed(true);
        passwordResetCodeRepository.save(savedCode);
    }

    private String normalizedEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
