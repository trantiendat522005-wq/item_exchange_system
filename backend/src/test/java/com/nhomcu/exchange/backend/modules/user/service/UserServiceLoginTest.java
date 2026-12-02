package com.nhomcu.exchange.backend.modules.user.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.nhomcu.exchange.backend.modules.user.dto.LoginRequest;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.PasswordResetCodeRepository;
import com.nhomcu.exchange.backend.modules.user.repository.RoleRepository;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;
import com.nhomcu.exchange.backend.security.JwtTokenUtils;

@ExtendWith(MockitoExtension.class)
class UserServiceLoginTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock JwtTokenUtils jwtTokenUtils;
    @Mock RoleRepository roleRepository;
    @Mock PasswordResetEmailService passwordResetEmailService;
    @Mock PasswordResetCodeRepository passwordResetCodeRepository;

    @InjectMocks UserService userService;

    @Test
    void logsInWithUsername() {
        User user = user("member", "member@example.com");
        when(userRepository.findByUsername("member")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password", "stored-hash")).thenReturn(true);
        when(jwtTokenUtils.generateToken("member")).thenReturn("jwt-token");

        assertEquals("jwt-token", userService.loginUser(new LoginRequest("member", "password")));

        verify(userRepository, never()).findByEmailIgnoreCase(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void logsInWithEmailIgnoringCaseAndOuterWhitespace() {
        User user = user("member", "member@example.com");
        when(userRepository.findByUsername(" MEMBER@EXAMPLE.COM ")).thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("member@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password", "stored-hash")).thenReturn(true);
        when(jwtTokenUtils.generateToken("member")).thenReturn("jwt-token");

        assertEquals(
                "jwt-token",
                userService.loginUser(new LoginRequest(" MEMBER@EXAMPLE.COM ", "password")));
    }

    @Test
    void rejectsIncorrectPasswordForEmailLogin() {
        User user = user("member", "member@example.com");
        when(userRepository.findByUsername("member@example.com")).thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("member@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong-password", "stored-hash")).thenReturn(false);

        assertThrows(
                RuntimeException.class,
                () -> userService.loginUser(new LoginRequest("member@example.com", "wrong-password")));
        verify(jwtTokenUtils, never()).generateToken(org.mockito.ArgumentMatchers.anyString());
    }

    private User user(String username, String email) {
        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setPassword("stored-hash");
        return user;
    }
}
