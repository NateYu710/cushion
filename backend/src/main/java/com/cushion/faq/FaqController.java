package com.cushion.faq;

import com.cushion.common.response.ApiResponse;
import com.cushion.faq.dto.FaqItemDTO;
import com.cushion.faq.repository.FaqRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * CUS-06 고객용 FAQ 목록 (docs/api/customer-chat.md). 고객만 부를 수 있다 (SecurityConfig).
 */
@RestController
@RequestMapping("/api/faqs")
public class FaqController {

    private final FaqRepository faqRepository;

    public FaqController(FaqRepository faqRepository) {
        this.faqRepository = faqRepository;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<FaqItemDTO>>> list() {
        List<FaqItemDTO> response = faqRepository.findAllByOrderByFaqIdAsc().stream()
            .map(FaqItemDTO::from)
            .toList();
        return ResponseEntity.ok(ApiResponse.success(response, "요청이 처리되었습니다."));
    }
}
