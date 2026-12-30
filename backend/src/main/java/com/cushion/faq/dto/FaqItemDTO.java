package com.cushion.faq.dto;

import com.cushion.faq.entity.Faq;

// CUS-06 응답의 한 줄. 답은 넣지 않는다. 고객이 질문을 고르면 CUS-07 이 준다
public record FaqItemDTO(Long faqId, String category, String question) {

    public static FaqItemDTO from(Faq faq) {
        return new FaqItemDTO(faq.getFaqId(), faq.getCategory(), faq.getQuestion());
    }
}
