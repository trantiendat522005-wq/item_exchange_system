package com.nhomcu.exchange.backend.modules.notification.service;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.nhomcu.exchange.backend.modules.chat.model.Conversation;
import com.nhomcu.exchange.backend.modules.notification.model.Notification;
import com.nhomcu.exchange.backend.modules.notification.repository.NotificationRepository;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;

@Service
public class NotificationService {

    private static final Logger logger = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final SimpMessagingTemplate messagingTemplate;

    public NotificationService(
            NotificationRepository notificationRepository,
            UserRepository userRepository,
            SimpMessagingTemplate messagingTemplate) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.messagingTemplate = messagingTemplate;
    }

    /** Lấy thông báo theo người nhận và sắp xếp mới nhất trước. */
    @Transactional(readOnly = true)
    public List<Notification> findForUser(String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản hiện tại."));
        return notificationRepository.findByUserIdOrderByCreatedAtDesc(user.getId());
    }

    /** Đánh dấu thông báo thuộc người dùng hiện tại đã đọc. */
    @Transactional
    public Notification markRead(String username, Long notificationId) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản hiện tại."));
        Notification notification = notificationRepository.findByNotificationIdAndUserId(notificationId, user.getId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thông báo."));
        notification.setIsRead(true);
        return notificationRepository.save(notification);
    }

    /** Tạo thông báo tin nhắn, lưu lịch sử và phát sự kiện WebSocket sau commit. */
    @Transactional
    public Notification createNewMessageNotification(
            User recipient,
            User sender,
            Conversation conversation,
            String messageContent) {
        String topic = conversation.getTopic();
        Notification notification = new Notification();
        notification.setUserId(recipient.getId());
        notification.setTitle(notificationTitle(sender.getUsername(), topic));
        notification.setContent(messageContent.trim());
        notification.setType("NEW_MESSAGE");
        notification.setReferenceId(conversation.getConversationId());
        notification.setIsRead(false);
        Notification saved = notificationRepository.save(notification);

        Map<String, Object> event = new LinkedHashMap<>();
        event.put("notificationId", saved.getNotificationId());
        event.put("type", saved.getType());
        event.put("title", saved.getTitle());
        event.put("content", saved.getContent());
        event.put("referenceId", saved.getReferenceId());
        event.put("conversationId", conversation.getConversationId());
        event.put("partnerId", sender.getId());
        event.put("partnerUsername", sender.getUsername());
        event.put("partnerName", sender.getFullName());
        event.put("targetItemTitle", topic);
        event.put("createdAt", saved.getCreatedAt());

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    messagingTemplate.convertAndSendToUser(
                            recipient.getUsername(), "/queue/matches", event);
                } catch (MessageDeliveryException exception) {
                    logger.error("Message notification was saved, but its WebSocket event could not be delivered.",
                            exception);
                }
            }
        });
        return saved;
    }

    private String notificationTitle(String senderUsername, String topic) {
        String title = topic == null || topic.isBlank()
                ? "Tin nhắn mới từ @" + senderUsername
                : "@" + senderUsername + " nhắn về " + topic;
        return title.length() <= 150 ? title : title.substring(0, 147) + "...";
    }
}
