package com.cushion.history.summary;

import java.time.LocalDateTime;

// 요약을 만드는 데 필요한 재료. DB에서 읽어 이 형태로 모은 뒤 Generator에 넘긴다.
// faqQuestion: consultation.faq_id 가 가리키는 FAQ 의 대표 질문. 없으면 null
// customerAnswer: AI 상담을 끝내며 고객이 한 대답 (CUS-04 가 저장한 result). 대답이 없으면 null
public record SummarySource(
        String status,
        String closedBy,
        String closeReason,
        LocalDateTime queuedAt,
        LocalDateTime acceptedAt,
        String existingCategory,
        String existingInquirySummary,
        String firstCustomerMessage,
        String faqQuestion,
        String customerAnswer,
        long abusiveCount
) {
}
