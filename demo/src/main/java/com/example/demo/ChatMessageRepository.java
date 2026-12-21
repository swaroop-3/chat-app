package com.example.demo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    @Query("""
        SELECT m FROM ChatMessage m
        WHERE (m.sender = :userA AND m.recipient = :userB)
           OR (m.sender = :userB AND m.recipient = :userA)
        ORDER BY m.createdAt ASC, m.id ASC
        """)
    List<ChatMessage> findConversation(@Param("userA") String userA, @Param("userB") String userB);
}