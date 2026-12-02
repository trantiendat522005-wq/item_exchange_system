package com.nhomcu.exchange.backend.modules.user.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.nhomcu.exchange.backend.modules.user.model.User;

public interface UserRepository extends JpaRepository<User, Long> {
    
    // Tìm kiếm người dùng theo tên đăng nhập
    Optional<User> findByUsername(String username);
    Optional<User> findByEmail(String email);
    Optional<User> findByEmailIgnoreCase(String email);
    boolean existsByEmailAndIdNot(String email, Long id);
    boolean existsByPhoneNumberAndIdNot(String phoneNumber, Long id);
    long countByIsActiveTrue();
    long countByIsActiveTrueAndLastActivityAtAfter(LocalDateTime lastActivityAt);
    long countByIsActiveFalse();
    long countByRoleRoleName(String roleName);
    long countByRoleRoleNameAndIsActiveTrue(String roleName);

    // Kiểm tra xem tên đăng nhập đã tồn tại trong database hay chưa
    boolean existsByUsername(String username);
}