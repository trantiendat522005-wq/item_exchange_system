package com.nhomcu.exchange.backend.modules.user.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.nhomcu.exchange.backend.modules.user.model.PasswordResetCode;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.dto.ResetPasswordRequest;
import com.nhomcu.exchange.backend.modules.user.repository.RoleRepository;
import com.nhomcu.exchange.backend.modules.user.repository.PasswordResetCodeRepository;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;
import com.nhomcu.exchange.backend.security.JwtTokenUtils;

@ExtendWith(MockitoExtension.class)
class UserServicePasswordResetTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock JwtTokenUtils jwtTokenUtils;
    @Mock RoleRepository roleRepository;
    @Mock PasswordResetEmailService passwordResetEmailService;
    @Mock PasswordResetCodeRepository passwordResetCodeRepository;

    @InjectMocks UserService userService;

    @Test
    void existingEmailCreatesTokenAndSendsResetEmail() {
        User user = new User();
        user.setEmail("user@example.com");
        when(passwordResetEmailService.isConfigured()).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.encode(org.mockito.ArgumentMatchers.anyString())).thenReturn("hashed-code");
        userService.requestPasswordReset("user@example.com");

        InOrder inOrder = inOrder(passwordResetEmailService, passwordResetCodeRepository);
        inOrder.verify(passwordResetEmailService).sendPasswordReset(
                org.mockito.ArgumentMatchers.eq("user@example.com"),
                org.mockito.ArgumentMatchers.matches("\\d{6}")
        );
        inOrder.verify(passwordResetCodeRepository).save(
                org.mockito.ArgumentMatchers.argThat(code ->
                        "user@example.com".equals(code.getEmail())
                                && "hashed-code".equals(code.getCodeHash())
                                && code.getExpiresAt().isAfter(LocalDateTime.now())
                                && Boolean.FALSE.equals(code.getUsed()))
        );
    }

    @Test
    void failedEmailDeliveryIsReportedAndDoesNotSaveResetCode() {
        User user = new User();
        user.setEmail("user@example.com");
        when(passwordResetEmailService.isConfigured()).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));
        org.mockito.Mockito.doThrow(new IllegalStateException("mail unavailable"))
                .when(passwordResetEmailService)
                .sendPasswordReset(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());

        assertThrows(
                IllegalStateException.class,
                () -> userService.requestPasswordReset("user@example.com"));

        verify(passwordResetCodeRepository, never()).findByEmail(org.mockito.ArgumentMatchers.anyString());
        verify(passwordResetCodeRepository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void validCodeUpdatesPasswordAndMarksCodeUsed() {
        User user = new User();
        user.setEmail("user@example.com");
        PasswordResetCode resetCode = new PasswordResetCode();
        resetCode.setEmail("user@example.com");
        resetCode.setCodeHash("stored-hash");
        resetCode.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        resetCode.setUsed(false);
        ResetPasswordRequest request = new ResetPasswordRequest(
                "USER@example.com", "123456", "NewPassword123", "NewPassword123");
        when(passwordResetCodeRepository.findByEmailAndUsedFalse("user@example.com"))
                .thenReturn(Optional.of(resetCode));
        when(passwordEncoder.matches("123456", "stored-hash")).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.encode("NewPassword123")).thenReturn("new-password-hash");

        userService.resetPassword(request);

        assertEquals("new-password-hash", user.getPassword());
        assertEquals(Boolean.TRUE, resetCode.getUsed());
        verify(userRepository).save(user);
        verify(passwordResetCodeRepository).save(resetCode);
    }

    @Test
    void unknownEmailDoesNotGenerateOrSendReset() {
        when(passwordResetEmailService.isConfigured()).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("unknown@example.com")).thenReturn(Optional.empty());

        assertDoesNotThrow(() -> userService.requestPasswordReset("unknown@example.com"));

        verify(jwtTokenUtils, never()).generatePasswordResetToken(org.mockito.ArgumentMatchers.anyString());
        verify(passwordResetEmailService, never())
                .sendPasswordReset(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void missingMailConfigurationIsReportedBeforeLookingUpEmail() {
        when(passwordResetEmailService.isConfigured()).thenReturn(false);

        assertThrows(
                PasswordResetEmailService.ConfigurationException.class,
                () -> userService.requestPasswordReset("user@example.com"));

        verify(userRepository, never()).findByEmailIgnoreCase(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void resetRejectsMismatchedPasswords() {
        ResetPasswordRequest request = new ResetPasswordRequest(
                "user@example.com", "123456", "NewPassword123", "DifferentPassword123");

        assertThrows(
                IllegalArgumentException.class,
                () -> userService.resetPassword(request));
    }
}
