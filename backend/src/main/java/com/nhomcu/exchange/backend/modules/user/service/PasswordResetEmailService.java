package com.nhomcu.exchange.backend.modules.user.service;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Service
public class PasswordResetEmailService {

    private static final Logger logger = LoggerFactory.getLogger(PasswordResetEmailService.class);

    private final String apiKey;
    private final String senderEmail;
    private final String senderName;
    private final RestClient restClient;

    public PasswordResetEmailService(
            @Value("${app.mail.brevo.api-key:}") String apiKey,
            @Value("${app.mail.brevo.sender-email:}") String senderEmail,
            @Value("${app.mail.brevo.sender-name:TradeHub}") String senderName) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.senderEmail = senderEmail == null ? "" : senderEmail.trim();
        this.senderName = (senderName == null || senderName.isBlank()) ? "TradeHub" : senderName.trim();

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10_000);
        factory.setReadTimeout(10_000);

        this.restClient = RestClient.builder()
                .baseUrl("https://api.brevo.com")
                .requestFactory(factory)
                .build();
    }

    public boolean isConfigured() {
        return !apiKey.isBlank() && !senderEmail.isBlank();
    }

    public void sendPasswordReset(String toEmail, String code) {
        if (!isConfigured()) {
            throw new ConfigurationException();
        }

        Map<String, Object> payload = Map.of(
                "sender", Map.of("name", senderName, "email", senderEmail),
                "to", List.of(Map.of("email", toEmail)),
                "subject", "Mã đặt lại mật khẩu TradeHub",
                "htmlContent", "<div style='font-family:Arial,sans-serif;line-height:1.6'>"
                        + "<h3>Yêu cầu đặt lại mật khẩu TradeHub</h3>"
                        + "<p>Mã xác nhận của bạn là: <strong style='font-size:20px;letter-spacing:2px'>"
                        + code + "</strong></p>"
                        + "<p>Mã có hiệu lực trong <b>15 phút</b>. Nếu bạn không thực hiện yêu cầu này, hãy bỏ qua email.</p>"
                        + "</div>"
        );

        try {
            restClient.post()
                    .uri("/v3/smtp/email")
                    .header("api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
            logger.info("Đã gửi email đặt lại mật khẩu qua Brevo tới {}", toEmail);
        } catch (RestClientResponseException ex) {
            logger.error("Brevo từ chối gửi mail (HTTP {}): {}", ex.getStatusCode(), ex.getResponseBodyAsString());
            throw new DeliveryException("Brevo HTTP " + ex.getStatusCode(), ex);
        } catch (Exception ex) {
            logger.error("Lỗi kết nối tới Brevo API: {}", ex.getMessage());
            throw new DeliveryException("Gửi email qua Brevo thất bại", ex);
        }
    }

    public static class ConfigurationException extends RuntimeException {
        public ConfigurationException() {
            super("Dịch vụ gửi email chưa được cấu hình.");
        }
    }

    public static class DeliveryException extends RuntimeException {
        public DeliveryException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}