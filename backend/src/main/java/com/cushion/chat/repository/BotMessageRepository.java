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
    // 버튼으로 고른 FAQ 질문(CUS-07)은 건너뛴다. 고객 메시지 중 버튼 질문에만 faq_id 가 있다.
    @Query("""
        SELECT m FROM Message m
        WHERE m.consultationId = :consultationId
          AND m.senderType = 'CUSTOMER'
          AND m.messageId < :messageId
          AND m.faqId IS NULL
        ORDER BY m.messageId DESC
        LIMIT 1
        """)
    Optional<Message> findPreviousTypedMessage(@Param("consultationId") long consultationId,
                                               @Param("messageId") long messageId);
}
