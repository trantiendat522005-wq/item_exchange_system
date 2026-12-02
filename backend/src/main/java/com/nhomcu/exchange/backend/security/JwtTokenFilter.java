package com.nhomcu.exchange.backend.security;

import java.io.IOException;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class JwtTokenFilter extends OncePerRequestFilter {

    private final JwtTokenUtils jwtTokenUtils;
    private final UserDetailsService userDetailsService; // Thêm UserDetailsService

    // Inject cả JwtTokenUtils và UserDetailsService qua constructor
    public JwtTokenFilter(JwtTokenUtils jwtTokenUtils, UserDetailsService userDetailsService) {
        this.jwtTokenUtils = jwtTokenUtils;
        this.userDetailsService = userDetailsService;
    }

    /** Trích xuất JWT từ request, xác thực và thiết lập thông tin đăng nhập cho SecurityContext. */
    @Override
    protected void doFilterInternal(HttpServletRequest request, 
                                    HttpServletResponse response, 
                                    FilterChain filterChain) throws ServletException, IOException {
        
        // 1. Lấy header Authorization từ request
        String authHeader = request.getHeader("Authorization");
        String username = null;
        String jwtToken = null;

        // 2. Kiểm tra xem header có bắt đầu bằng "Bearer " không
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            jwtToken = authHeader.substring(7);
            try {
                username = jwtTokenUtils.extractUsernameFromToken(jwtToken);
            } catch (Exception e) {
                logger.error("Không thể trích xuất thông tin từ JWT Token: " + e.getMessage());
            }
        }

        // 3. Nếu có username và chưa có thông tin xác thực trong SecurityContext
        if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            
            if (jwtTokenUtils.validateJwtToken(jwtToken)) {
                // Load UserDetails từ Database để lấy đầy đủ thông tin và phân quyền (Authorities)
                UserDetails userDetails = this.userDetailsService.loadUserByUsername(username);

                if (userDetails.isEnabled()) {
                    UsernamePasswordAuthenticationToken authenticationToken =
                            new UsernamePasswordAuthenticationToken(
                                    userDetails,
                                    null,
                                    userDetails.getAuthorities()
                            );
                    authenticationToken.setDetails(
                            new WebAuthenticationDetailsSource().buildDetails(request)
                    );
                    SecurityContextHolder.getContext().setAuthentication(authenticationToken);
                }
            }
        }

        // Cho phép request đi tiếp đến Filter tiếp theo hoặc Controller
        filterChain.doFilter(request, response);
    }
}
