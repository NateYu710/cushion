package com.cushion.chat.service;

import com.cushion.chat.dto.BotMessageItemDTO;
import com.cushion.chat.dto.FaqMessageResponseDTO;
import com.cushion.chat.entity.Consultation;
import com.cushion.chat.entity.Message;
import com.cushion.chat.repository.ConsultationRepository;
import com.cushion.chat.repository.MessageRepository;
import com.cushion.common.exception.BusinessException;
import com.cushion.common.exception.ErrorCode;
import com.cushion.faq.entity.Faq;
import com.cushion.faq.repository.FaqRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CUS-07 고객이 버튼으로 고른 FAQ 의 질문과 답을 상담에 남긴다 (docs/api/customer-chat.md).
 *
 * 저장된 답을 그대로 준다. AI 와 키워드 매칭을 부르지 않으므로 AI 가 꺼져도 답이 나온다.
 */
@Service
public class FaqMessageService {

    private final ConsultationRepository consultationRepository;
    private final MessageRepository messageRepository;
    private final FaqRepository faqRepository;

    public FaqMessageService(ConsultationRepository consultationRepository,
                             MessageRepository messageRepository,
                             FaqRepository faqRepository) {
        this.consultationRepository = consultationRepository;
        this.messageRepository = messageRepository;
        this.faqRepository = faqRepository;
    }

    @Transactional
    public FaqMessageResponseDTO send(long chatId, long customerId, long faqId) {
        // 잠금은 이 트랜잭션의 첫 조회여야 한다. 연속 클릭과 상담원 연결·종료가 겹쳐도 한 건씩 처리된다
        Consultation consultation = consultationRepository.findWithLockByConsultationId(chatId)
            .orElseThrow(() -> new BusinessException(ErrorCode.CHAT_NOT_FOUND));
        if (consultation.getCustomerId() != customerId) {
            throw new BusinessException(ErrorCode.CHAT_ACCESS_DENIED);
        }
        BotMessageService.requireBotChat(consultation.getStatus());

        Faq faq = faqRepository.findById(faqId)
            .orElseThrow(() -> new BusinessException(ErrorCode.FAQ_NOT_FOUND));

        // 질문에도 faq_id 를 적는다. 직접 입력한 질문에는 없어서, 반복 질문 판정(CUS-02)이 버튼 질문을 건너뛸 수 있다
        Message question = BotMessageService.newMessage(
            chatId, BotMessageService.SENDER_CUSTOMER, customerId, faq.getQuestion());
        question.setFaqId(faq.getFaqId());
        messageRepository.save(question);

        Message answer = BotMessageService.newMessage(chatId, BotMessageService.SENDER_BOT, null, faq.getAnswer());
        answer.setFaqId(faq.getFaqId());
        messageRepository.save(answer);

        // 문의 유형은 CUS-02 와 같이 상담에서 처음 본 FAQ 로 정한다 (이미 있으면 그대로)
        consultation.recordFirstFaqMatch(faq.getFaqId(), faq.getCategory());

        return new FaqMessageResponseDTO(
            BotMessageItemDTO.from(question), BotMessageItemDTO.from(answer), faq.getFaqId());
    }
}
