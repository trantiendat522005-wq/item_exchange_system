package com.nhomcu.exchange.backend.modules.user.service;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Service
public class PasswordResetEmailService {

    private static final Logger logger = LoggerFactory.getLogger(PasswordResetEmailService.class);

    private final String webhookUrl;
    private final String webhookSecret;
    private final RestClient restClient;

    public PasswordResetEmailService(
            @Value("${app.mail.webhook.url:}") String webhookUrl,
            @Value("${app.mail.webhook.secret:}") String webhookSecret) {
        this.webhookUrl = webhookUrl == null ? "" : webhookUrl.trim();
        this.webhookSecret = webhookSecret == null ? "" : webhookSecret.trim();

        HttpClient httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(10))
                .build();

        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(15));

        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .build();
    }

    public boolean isConfigured() {
        return !webhookUrl.isBlank() && !webhookSecret.isBlank();
    }

    public void sendPasswordReset(String toEmail, String code) {
        if (!isConfigured()) {
            throw new ConfigurationException();
        }

        Map<String, String> payload = Map.of(
                "secret", webhookSecret,
                "to", toEmail,
                "subject", "Mã đặt lại mật khẩu TradeHub",
                "html", "<div style='font-family:Arial,sans-serif;line-height:1.6'>"
                        + "<h3>Yêu cầu đặt lại mật khẩu TradeHub</h3>"
                        + "<p>Mã xác nhận của bạn là: <strong style='font-size:20px;letter-spacing:2px'>"
                        + code + "</strong></p>"
                        + "<p>Mã có hiệu lực trong <b>15 phút</b>. Nếu bạn không thực hiện yêu cầu này, hãy bỏ qua email.</p>"
                        + "</div>"
        );

        try {
            String response = restClient.post()
                    .uri(webhookUrl)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(String.class);

            if (response == null || !response.contains("\"ok\":true")) {
                logger.error("Google Apps Script trả về lỗi: {}", response);
                throw new DeliveryException("Apps Script trả về lỗi: " + response, null);
            }
            logger.info("Đã gửi email đặt lại mật khẩu qua Google Apps Script tới {}", toEmail);
        } catch (DeliveryException ex) {
            throw ex;
        } catch (RestClientResponseException ex) {
            logger.error("Google Apps Script HTTP {}: {}", ex.getStatusCode(), ex.getResponseBodyAsString());
            throw new DeliveryException("Apps Script HTTP " + ex.getStatusCode(), ex);
        } catch (Exception ex) {
            logger.error("Lỗi kết nối tới Google Apps Script: {}", ex.getMessage());
            throw new DeliveryException("Gửi email thất bại", ex);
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