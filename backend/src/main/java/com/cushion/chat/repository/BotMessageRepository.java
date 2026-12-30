package com.cushion.chat.repository;

import com.cushion.chat.entity.Message;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/**
 * AI 상담(CUS-02) 전용 메시지 조회.
 * MessageRepository 는 상담원 채팅 담당 파일이라 같이 고치면 충돌이 나서 따로 둔다. 같은 message 테이블을 쓴다.
 */
public interface BotMessageRepository extends Repository<Message, Long> {

    // 반복 질문 판정용: 이번 메시지 앞에서 고객이 마지막으로 직접 입력한 메시지.
    // 버튼으로 고른 FAQ 질문(CUS-07)은 건너뛴다. 바로 다음 줄이 faq_id 가 있는 AI 답이면 버튼 질문이다.
    // 지금은 CUS-07 만 message.faq_id 를 채운다. AI 답변도 채우게 되면 이 조건을 바꿔야 한다 (ai-design.md Q10)
    @Query("""
        SELECT m FROM Message m
        WHERE m.consultationId = :consultationId
          AND m.senderType = 'CUSTOMER'
          AND m.messageId < :messageId
          AND NOT EXISTS (
            SELECT 1 FROM Message answer
            WHERE answer.senderType = 'AI'
              AND answer.faqId IS NOT NULL
              AND answer.messageId = (
                SELECT MIN(later.messageId) FROM Message later
                WHERE later.consultationId = :consultationId AND later.messageId > m.messageId))
        ORDER BY m.messageId DESC
        LIMIT 1
        """)
    Optional<Message> findPreviousTypedMessage(@Param("consultationId") long consultationId,
                                               @Param("messageId") long messageId);
}
