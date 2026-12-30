package com.cushion.chat.controller;

import com.cushion.chat.dto.FaqMessageRequestDTO;
import com.cushion.chat.dto.FaqMessageResponseDTO;
import com.cushion.chat.service.FaqMessageService;
import com.cushion.common.response.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * CUS-07 고른 FAQ 를 상담에 남기기. 고객만 부를 수 있다 (SecurityConfig).
 */
@RestController
@RequestMapping("/api/chats")
public class FaqMessageController {

    private final FaqMessageService faqMessageService;

    public FaqMessageController(FaqMessageService faqMessageService) {
        this.faqMessageService = faqMessageService;
    }

    @PostMapping("/{chatId}/faq-messages")
    public ResponseEntity<ApiResponse<FaqMessageResponseDTO>> send(
        @PathVariable long chatId,
        @Valid @RequestBody FaqMessageRequestDTO request,
        Authentication authentication) {

        FaqMessageResponseDTO response =
            faqMessageService.send(chatId, ChatAuth.memberId(authentication), request.faqId());
        return ResponseEntity.ok(ApiResponse.success(response, "FAQ 답변을 불러왔습니다."));
    }
}
