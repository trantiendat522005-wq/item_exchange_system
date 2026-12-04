package com.nhomcu.exchange.backend.modules.user.service;

import java.io.UnsupportedEncodingException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import jakarta.mail.MessagingException;

@Service
public class PasswordResetEmailService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetEmailService.class);

    public static class ConfigurationException extends RuntimeException {
        public ConfigurationException() {
            super("Dịch vụ gửi email chưa được cấu hình SMTP.");
        }
    }

    public static class DeliveryException extends RuntimeException {
        public DeliveryException() {
            super("Không thể gửi email đặt lại mật khẩu lúc này.");
        }
    }

    private final JavaMailSender mailSender;
    private final String fromAddress;
    private final String fromName;
    private final String smtpHost;
    private final String smtpUsername;
    private final String smtpPassword;

    public PasswordResetEmailService(
            JavaMailSender mailSender,
            @Value("${app.mail.from:}") String fromAddress,
            @Value("${app.mail.from-name:TradeHub}") String fromName,
            @Value("${spring.mail.host:}") String smtpHost,
            @Value("${spring.mail.username:}") String smtpUsername,
            @Value("${spring.mail.password:}") String smtpPassword) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
        this.fromName = fromName;
        this.smtpHost = smtpHost;
        this.smtpUsername = smtpUsername;
        this.smtpPassword = smtpPassword;
    }

    public boolean isConfigured() {
        boolean fromConfigured = hasText(fromAddress);
        boolean hostConfigured = hasText(smtpHost);
        boolean usernameConfigured = hasText(smtpUsername);
        boolean passwordConfigured = hasText(smtpPassword);
        boolean configured = fromConfigured && hostConfigured
                && usernameConfigured && passwordConfigured;
        if (!configured) {
            log.warn("SMTP configuration incomplete: from={}, host={}, username={}, password={}",
                    fromConfigured, hostConfigured, usernameConfigured, passwordConfigured);
        }
        return configured;
    }

    public void sendPasswordReset(String email, String token) {
        if (!isConfigured()) {
            throw new ConfigurationException();
        }
        try {
            var mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");
            helper.setFrom(fromAddress.trim(), fromName);
            helper.setTo(email.trim());
            helper.setSubject("TradeHub - Đặt lại mật khẩu");
            helper.setText("""
                Xin chào,

                Bạn đã yêu cầu đặt lại mật khẩu cho tài khoản TradeHub.
                Mã xác nhận của bạn là:

                %s

                Mã có hiệu lực trong 15 phút.

                Nếu bạn không yêu cầu, vui lòng bỏ qua email này.
                """.formatted(token), false);
            mailSender.send(mimeMessage);
            log.info("Đã gửi mã đặt lại mật khẩu qua SMTP tới {}", maskEmail(email));
        } catch (MessagingException | UnsupportedEncodingException | RuntimeException exception) {
            log.error("Không thể gửi email đặt lại mật khẩu qua SMTP tới {}", maskEmail(email), exception);
            throw new DeliveryException();
        }
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String maskEmail(String email) {
        int at = email == null ? -1 : email.indexOf('@');
        if (at <= 1) return "***";
        return email.substring(0, 1) + "***" + email.substring(at);
    }
}