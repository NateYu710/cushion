package com.cushion.chat.service;

import com.cushion.chat.dto.FaqMessageResponseDTO;
import com.cushion.chat.entity.Consultation;
import com.cushion.chat.entity.Message;
import com.cushion.chat.repository.ConsultationRepository;
import com.cushion.chat.repository.MessageRepository;
import com.cushion.common.exception.BusinessException;
import com.cushion.common.exception.ErrorCode;
import com.cushion.faq.entity.Faq;
import com.cushion.faq.repository.FaqRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FaqMessageServiceTest {

    private static final long CHAT_ID = 1L;
    private static final long CUSTOMER_ID = 100L;

    private ConsultationRepository consultationRepository;
    private MessageRepository messageRepository;
    private FaqRepository faqRepository;
    private FaqMessageService service;
    private Consultation consultation;

    @BeforeEach
    void setUp() {
        consultationRepository = mock(ConsultationRepository.class);
        messageRepository = mock(MessageRepository.class);
        faqRepository = mock(FaqRepository.class);
        service = new FaqMessageService(consultationRepository, messageRepository, faqRepository);

        consultation = Consultation.start(CUSTOMER_ID, 1L);   // AI_CHAT
        when(consultationRepository.findWithLockByConsultationId(CHAT_ID)).thenReturn(Optional.of(consultation));
        when(messageRepository.save(any(Message.class))).thenAnswer(invocation -> invocation.getArgument(0));
        givenFaq(5L, "청구·환불", "요금은 언제 빠져나가요?", "다음 달 25일에 빠져나가요.");
        givenFaq(13L, "로밍·부가서비스", "로밍은 어떻게 신청해요?", "앱에서 신청해요.");
    }

    private void givenFaq(long faqId, String category, String question, String answer) {
        Faq faq = mock(Faq.class);
        when(faq.getFaqId()).thenReturn(faqId);
        when(faq.getCategory()).thenReturn(category);
        when(faq.getQuestion()).thenReturn(question);
        when(faq.getAnswer()).thenReturn(answer);
        when(faqRepository.findById(faqId)).thenReturn(Optional.of(faq));
    }

    @Test
    @DisplayName("고객 질문과 AI 답 두 줄을 저장하고, 답에만 faq_id 를 적는다")
    void sendSavesQuestionAndAnswer() {
        FaqMessageResponseDTO response = service.send(CHAT_ID, CUSTOMER_ID, 5L);

        ArgumentCaptor<Message> saved = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository, times(2)).save(saved.capture());
        List<Message> messages = saved.getAllValues();
        assertThat(messages).extracting(Message::getSenderType).containsExactly("CUSTOMER", "AI");
        assertThat(messages).extracting(Message::getSenderId).containsExactly(CUSTOMER_ID, null);
        assertThat(messages).extracting(Message::getFaqId).containsExactly(null, 5L);
        assertThat(response.customerMessage().content()).isEqualTo("요금은 언제 빠져나가요?");
        assertThat(response.botMessage().content()).isEqualTo("다음 달 25일에 빠져나가요.");
        assertThat(response.faqId()).isEqualTo(5L);
    }

    @Test
    @DisplayName("문의 유형은 처음 본 FAQ 로 남고 다음 FAQ 가 덮어쓰지 않는다")
    void sendKeepsFirstFaqAsCategory() {
        service.send(CHAT_ID, CUSTOMER_ID, 5L);
        service.send(CHAT_ID, CUSTOMER_ID, 13L);

        assertThat(consultation.getFaqId()).isEqualTo(5L);
        assertThat(consultation.getInquiryCategory()).isEqualTo("청구·환불");
        verify(messageRepository, times(4)).save(any());
    }

    @Test
    @DisplayName("없는 FAQ 면 FAQ_NOT_FOUND")
    void sendWhenFaqNotFound() {
        assertRejected(999L, ErrorCode.FAQ_NOT_FOUND);
        assertThat(consultation.getFaqId()).isNull();
    }

    @Test
    @DisplayName("없는 상담이면 CHAT_NOT_FOUND")
    void sendWhenChatNotFound() {
        when(consultationRepository.findWithLockByConsultationId(CHAT_ID)).thenReturn(Optional.empty());

        assertRejected(5L, ErrorCode.CHAT_NOT_FOUND);
    }

    @Test
    @DisplayName("다른 고객의 상담이면 CHAT_ACCESS_DENIED")
    void sendWhenNotOwner() {
        when(consultationRepository.findWithLockByConsultationId(CHAT_ID))
            .thenReturn(Optional.of(Consultation.start(999L, 1L)));

        assertRejected(5L, ErrorCode.CHAT_ACCESS_DENIED);
    }

    @Test
    @DisplayName("상담원 대기 중이면 CHAT_NOT_IN_BOT")
    void sendWhenQueued() {
        consultation.handoff();

        assertRejected(5L, ErrorCode.CHAT_NOT_IN_BOT);
    }

    @Test
    @DisplayName("종료된 상담이면 CHAT_CLOSED")
    void sendWhenClosed() {
        consultation.close("CUSTOMER", "NORMAL");

        assertRejected(5L, ErrorCode.CHAT_CLOSED);
    }

    private void assertRejected(long faqId, ErrorCode expected) {
        assertThatThrownBy(() -> service.send(CHAT_ID, CUSTOMER_ID, faqId))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(expected);
        verify(messageRepository, never()).save(any());
    }
}
