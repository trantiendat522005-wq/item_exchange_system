package com.nhomcu.exchange.backend.modules.chat.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.nhomcu.exchange.backend.modules.chat.model.ChatMessage;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    @Query("SELECT m FROM ChatMessage m WHERE (m.senderId = :userA AND m.receiverId = :userB) OR (m.senderId = :userB AND m.receiverId = :userA) ORDER BY m.sentAt ASC, m.messageId ASC")
    List<ChatMessage> findConversationMessages(@Param("userA") Long userA, @Param("userB") Long userB);

    List<ChatMessage> findByConversationIdOrderBySentAtAscMessageIdAsc(Long conversationId);

    List<ChatMessage> findFirst10ByConversationIdOrderBySentAtDescMessageIdDesc(Long conversationId);

    @Query("SELECT m FROM ChatMessage m WHERE m.senderId = :userId OR m.receiverId = :userId ORDER BY m.sentAt DESC, m.messageId DESC")
    List<ChatMessage> findAllByParticipant(@Param("userId") Long userId);
}