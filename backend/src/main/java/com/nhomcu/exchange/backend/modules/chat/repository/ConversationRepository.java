package com.nhomcu.exchange.backend.modules.chat.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.nhomcu.exchange.backend.modules.chat.model.Conversation;

public interface ConversationRepository extends JpaRepository<Conversation, Long> {
    Optional<Conversation> findByUserLowIdAndUserHighId(Long userLowId, Long userHighId);

    @Query("select c from Conversation c where c.userLowId = :userId or c.userHighId = :userId order by c.createdAt desc")
    List<Conversation> findAllByParticipant(@Param("userId") Long userId);

    @Query("select c from Conversation c where c.conversationId = :id and (c.userLowId = :userId or c.userHighId = :userId)")
    Optional<Conversation> findParticipantConversation(@Param("id") Long id, @Param("userId") Long userId);
}
