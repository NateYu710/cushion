"use client";

import { useState } from "react";

// 두 단계 FAQ 버튼: 문의 유형 → 질문. 그리기만 한다.
// 목록을 받고 고른 질문을 보내는 일은 ChatRoom 이 한다. 디자인을 바꿀 때는 이 파일만 고치면 된다.
//  - faqs: [{ faqId, category, question }] (CUS-06)
//  - onSelect(faq): 질문을 눌렀을 때. 유형을 누르는 것은 이 안에서만 처리하고 저장하지 않는다
export default function FaqButtons({ faqs, disabled, onSelect }) {
  const [category, setCategory] = useState(null);

  if (category === null) {
    const categories = [...new Set(faqs.map((faq) => faq.category))];
    return (
      <div className="chip-row" role="group" aria-label="문의 유형">
        {categories.map((name) => (
          <button key={name} type="button" className="chip" onClick={() => setCategory(name)} disabled={disabled}>
            {name}
          </button>
        ))}
      </div>
    );
  }

  return (
    <div className="chip-row" role="group" aria-label={`${category} 질문`}>
      {faqs
        .filter((faq) => faq.category === category)
        .map((faq) => (
          <button key={faq.faqId} type="button" className="chip" onClick={() => onSelect(faq)} disabled={disabled}>
            {faq.question}
          </button>
        ))}
      <button type="button" className="chip" onClick={() => setCategory(null)} disabled={disabled}>
        ← 처음으로
      </button>
    </div>
  );
}
