package com.nhomcu.exchange.backend.suite;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.nhomcu.exchange.backend.modules.chat.model.ChatMessage;
import com.nhomcu.exchange.backend.modules.deal.model.ExchangeDeal;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.notification.model.Notification;
import com.nhomcu.exchange.backend.modules.user.model.User;

import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;

@DisplayName("1. Unit Test - Kiểm tra Entity, @PrePersist/@PreUpdate và Unicode")
class ModelUnitTest {

    @Test
    @DisplayName("User: tự sinh createdAt/updatedAt, isActive mặc định true và giữ tiếng Việt")
    void userLifecycleAndDefaults() throws Exception {
        User user = new User("nguyenvana", "hashed_pw", "vana@example.com", "Nguyễn Văn Ánh");
        user.setBio("Sinh viên CNTT thích trao đổi đồ công nghệ");
        user.setIsActive(null);

        invokeLifecycle(user, PrePersist.class);

        assertNotNull(user.getCreatedAt(), "User.createdAt không được null sau @PrePersist");
        assertNotNull(user.getUpdatedAt(), "User.updatedAt không được null sau @PrePersist");
        assertEquals(Boolean.TRUE, user.getIsActive(), "User.isActive mặc định phải là true");
        assertEquals("Nguyễn Văn Ánh", user.getFullName());

        LocalDateTime oldUpdated = user.getUpdatedAt().minusMinutes(5);
        user.setUpdatedAt(oldUpdated);
        invokeLifecycle(user, PreUpdate.class);
        assertTrue(user.getUpdatedAt().isAfter(oldUpdated), "User.updatedAt phải cập nhật sau @PreUpdate");
    }

    @Test
    @DisplayName("Item: không bị null trường bắt buộc kể cả khi bị set null trước khi lưu")
    void itemLifecycleAndDefaults() throws Exception {
        Item item = new Item();
        item.setUserId(1L);
        item.setCategoryId(1);
        item.setTitle("Bàn phím cơ tiếng Việt");
        item.setSlug("ban-phim-co-tieng-viet");
        item.setDescription("Còn mới 98%, muốn đổi sang chuột không dây");
        item.setCity("TP. Hồ Chí Minh");
        item.setCreatedAt(null);
        item.setUpdatedAt(null);
        item.setConditionStatus(null);
        item.setEstimatedValue(null);
        item.setTradeMethod(null);
        item.setViewCount(null);
        item.setStatus(null);

        invokeLifecycle(item, PrePersist.class);

        assertNotNull(item.getCreatedAt());
        assertNotNull(item.getUpdatedAt());
        assertEquals("USED_GOOD", item.getConditionStatus());
        assertEquals(BigDecimal.ZERO, item.getEstimatedValue());
        assertEquals("BOTH", item.getTradeMethod());
        assertEquals(0, item.getViewCount());
        assertEquals("AVAILABLE", item.getStatus());

        LocalDateTime oldUpdated = item.getUpdatedAt().minusMinutes(5);
        item.setUpdatedAt(oldUpdated);
        invokeLifecycle(item, PreUpdate.class);
        assertTrue(item.getUpdatedAt().isAfter(oldUpdated));
    }

    @Test
    @DisplayName("ExchangeDeal: tự gán mặc định status/cashTopup/topupDirection và timestamps")
    void exchangeDealLifecycleAndDefaults() throws Exception {
        ExchangeDeal deal = new ExchangeDeal();
        deal.setRequesterId(1L);
        deal.setReceiverId(2L);
        deal.setTargetItemId(10L);
        deal.setNote("Hẹn gặp ở Thủ Đức cuối tuần");
        deal.setCreatedAt(null);
        deal.setUpdatedAt(null);
        deal.setCashTopup(null);
        deal.setTopupDirection(null);
        deal.setStatus(null);

        invokeLifecycle(deal, PrePersist.class);

        assertNotNull(deal.getCreatedAt());
        assertNotNull(deal.getUpdatedAt());
        assertEquals(BigDecimal.ZERO, deal.getCashTopup());
        assertEquals("NONE", deal.getTopupDirection());
        assertEquals("PENDING", deal.getStatus());
    }

    @Test
    @DisplayName("ChatMessage: tự gán sentAt, isRead=false, messageType=TEXT")
    void chatMessageLifecycleAndDefaults() throws Exception {
        ChatMessage msg = new ChatMessage();
        msg.setSenderId(1L);
        msg.setReceiverId(2L);
        msg.setContent("Chào bạn, món này còn không?");
        msg.setSentAt(null);
        msg.setIsRead(null);
        msg.setMessageType(null);

        invokeLifecycle(msg, PrePersist.class);

        assertNotNull(msg.getSentAt());
        assertEquals(Boolean.FALSE, msg.getIsRead());
        assertEquals("TEXT", msg.getMessageType());
    }

    @Test
    @DisplayName("Notification: tự gán createdAt và isRead=false")
    void notificationLifecycleAndDefaults() throws Exception {
        Notification notification = new Notification();
        notification.setUserId(1L);
        notification.setTitle("Yêu cầu trao đổi mới");
        notification.setContent("Bạn có một đề nghị đổi đồ mới");
        notification.setType("DEAL_REQUEST");
        notification.setCreatedAt(null);
        notification.setIsRead(null);

        invokeLifecycle(notification, PrePersist.class);

        assertNotNull(notification.getCreatedAt());
        assertEquals(Boolean.FALSE, notification.getIsRead());
    }

    private void invokeLifecycle(Object entity, Class<? extends Annotation> annotation) throws Exception {
        boolean invoked = false;
        for (Class<?> c = entity.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method method : c.getDeclaredMethods()) {
                if (method.isAnnotationPresent(annotation)) {
                    method.setAccessible(true);
                    method.invoke(entity);
                    invoked = true;
                }
            }
        }
        assertTrue(invoked, entity.getClass().getSimpleName() + " thiếu hàm gắn @" + annotation.getSimpleName());
    }
}