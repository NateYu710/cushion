package com.cushion.faq.repository;

import com.cushion.faq.entity.Faq;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FaqRepository extends JpaRepository<Faq, Long> {

    // CUS-06: faq_id 순서가 문의 유형 순서다 (docs/faq.md)
    List<Faq> findAllByOrderByFaqIdAsc();
}
