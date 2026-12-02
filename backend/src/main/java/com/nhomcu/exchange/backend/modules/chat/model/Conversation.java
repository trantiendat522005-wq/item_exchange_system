package com.nhomcu.exchange.backend.modules.chat.model;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "conversations", uniqueConstraints = @UniqueConstraint(
        name = "uq_conversation_participants", columnNames = {"user_low_id", "user_high_id"}))
public class Conversation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "conversation_id")
    private Long conversationId;

    @Column(name = "user_low_id", nullable = false)
    // ID thấp hơn được lưu để duy trì cặp người tham gia duy nhất không phụ thuộc thứ tự tạo.
    private Long userLowId;

    @Column(name = "user_high_id", nullable = false)
    // ID cao hơn, ghép cùng userLowId thành khóa duy nhất của hội thoại.
    private Long userHighId;

    @Column(name = "topic", length = 200)
    private String topic;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getConversationId() { return conversationId; }
    public void setConversationId(Long conversationId) { this.conversationId = conversationId; }
    public Long getUserLowId() { return userLowId; }
    public void setUserLowId(Long userLowId) { this.userLowId = userLowId; }
    public Long getUserHighId() { return userHighId; }
    public void setUserHighId(Long userHighId) { this.userHighId = userHighId; }
    public String getTopic() { return topic; }
    public void setTopic(String topic) { this.topic = topic; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
