package com.nhomcu.exchange.backend.security;

import java.security.Key;
import java.util.Date;

import org.springframework.stereotype.Component;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;

/**
 * Tiện ích hỗ trợ quản lý vòng đời của JWT (JSON Web Token).
 * Chức năng: Tạo token, trích xuất thông tin người dùng từ token và kiểm tra tính hợp lệ.
 */
@Component
public class JwtTokenUtils {

    // Khóa bí mật dùng để ký token (Đảm bảo tính bảo mật, tránh bị giả mạo)
    private final String JWT_SECRET_KEY = "knd-exchange-system-secure-secret-key-2026-very-long-string-for-security";
    
    // Thời gian sống của Token: 24 giờ (tính bằng mili-giây)
    private final long JWT_EXPIRATION_TIME = 30L * 24 * 60 * 60 * 1000;

    /**
     * Chuyển đổi chuỗi khóa bí mật thành đối tượng Key mã hóa chuẩn HMAC-SHA.
     */
    private Key getSigningKey() {
        return Keys.hmacShaKeyFor(JWT_SECRET_KEY.getBytes());
    }

    /**
     * Tạo mã thông báo JWT dựa trên tên tài khoản (Username).
     * @param username Tên đăng nhập của người dùng
     * @return Chuỗi Token đã được mã hóa
     */
    public String generateToken(String username) {
        Date currentDate = new Date();
        Date expiryDate = new Date(currentDate.getTime() + JWT_EXPIRATION_TIME);

        return Jwts.builder()
                .setSubject(username)
                .setIssuedAt(currentDate)
                .setExpiration(expiryDate)
                .signWith(getSigningKey(), SignatureAlgorithm.HS512)
                .compact();
    }

    /** Tạo JWT ngắn hạn dành riêng cho luồng đặt lại mật khẩu. */
    public String generatePasswordResetToken(String email) {
        Date now = new Date();
        return Jwts.builder()
                .setSubject(email)
                .claim("purpose", "password-reset")
                .setIssuedAt(now)
                .setExpiration(new Date(now.getTime() + 15 * 60 * 1000L))
                .signWith(getSigningKey(), SignatureAlgorithm.HS512)
                .compact();
    }

    /** Đọc email và xác nhận token reset có đúng mục đích sử dụng. */
    public String extractPasswordResetEmail(String token) {
        Claims claims = Jwts.parserBuilder()
                .setSigningKey(getSigningKey())
                .build()
                .parseClaimsJws(token)
                .getBody();
        if (!"password-reset".equals(claims.get("purpose", String.class))) {
            throw new JwtException("JWT is not a password reset token.");
        }
        return claims.getSubject();
    }

    /**
     * Trích xuất tên đăng nhập từ chuỗi Token khi Client gửi lên kèm request.
     * @param token Chuỗi JWT Token
     * @return Tên đăng nhập nằm bên trong token
     */
    public String extractUsernameFromToken(String token) {
        Claims claims = Jwts.parserBuilder()
                .setSigningKey(getSigningKey())
                .build()
                .parseClaimsJws(token)
                .getBody();
        return claims.getSubject();
    }

    /**
     * Kiểm tra tính hợp lệ của Token (Hết hạn, sai chữ ký, hoặc bị sửa đổi).
     * @param token Chuỗi JWT Token cần kiểm tra
     * @return true nếu token hợp lệ, ngược lại false
     */
    public boolean validateJwtToken(String token) {
        try {
            Jwts.parserBuilder()
                .setSigningKey(getSigningKey())
                .build()
                .parseClaimsJws(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            // Token không hợp lệ hoặc đã hết hạn
            return false;
        }
    }
}