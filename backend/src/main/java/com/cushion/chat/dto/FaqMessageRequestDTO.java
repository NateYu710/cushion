package com.cushion.chat.dto;

import jakarta.validation.constraints.NotNull;

// CUS-07 요청. 질문과 답은 받지 않는다. 서버가 faq 테이블에서 읽는다
public record FaqMessageRequestDTO(@NotNull Long faqId) {
}
