package com.cushion.chat.dto;

// CUS-04 요청 (선택). AI 상담을 끝낼 때 "궁금한 점이 해결됐나요?"에 대한 고객의 대답. 대기 취소는 보내지 않는다
public record CancelRequestDTO(Boolean resolved) {
}
