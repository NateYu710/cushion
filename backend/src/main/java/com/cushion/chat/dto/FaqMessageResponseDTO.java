package com.cushion.chat.dto;

// CUS-07 응답. 메시지 모양은 CUS-02 와 같다
public record FaqMessageResponseDTO(
    BotMessageItemDTO customerMessage,
    BotMessageItemDTO botMessage,
    Long faqId
) {
}
