package com.cushion.chat.service;

import com.cushion.auth.jwt.JwtProvider;
import com.cushion.chat.dto.BotMessageResponseDTO;
import com.cushion.chat.dto.ChatHistoryResponseDTO;
import com.cushion.chat.entity.HandoffReason;
import com.cushion.common.exception.BusinessException;
import com.cushion.common.exception.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import jakarta.servlet.Filter;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CUS-06·07 을 실제 MySQL 로 확인한다: 권한, 저장된 두 줄, 연속 클릭, 반복 질문, 상담원 인계, 요약.
 *
 * DB 가 필요하므로 DB_USERNAME 환경 변수가 있을 때만 실행한다 (평소 ./gradlew test 에서는 건너뜀).
 * 테스트용 고객·상담을 새로 만들고, 끝나면 만든 행을 모두 지운다. 시드 데이터는 읽기만 한다.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "DB_USERNAME", matches = ".+")
class FaqMessageDbTest {

    private static final long AGENT_ID = 5L;     // 시드 agent04 (다른 DB 테스트와 겹치지 않게)
    private static final long BILLING_FAQ = 5L;  // 시드 「요금은 언제 빠져나가요?」
    private static final String BILLING_QUESTION = "요금은 언제 빠져나가요?";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private FaqMessageService faqMessageService;

    @Autowired
    private BotMessageService botMessageService;

    @Autowired
    private CustomerChatService customerChatService;

    @Autowired
    private ChatHistoryService chatHistoryService;

    @Autowired
    private JwtProvider jwtProvider;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private SimpMessagingTemplate messagingTemplate;

    private MockMvc mockMvc;
    private long customerId;
    private long chatId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
            .build();
        String loginId = "it-faq-" + UUID.randomUUID().toString().substring(0, 8);
        jdbc.update("""
            INSERT INTO member (login_id, password, name, role, status)
            VALUES (?, 'x', 'FAQ테스트', 'CUSTOMER', 'ACTIVE')
            """, loginId);
        customerId = jdbc.queryForObject("SELECT member_id FROM member WHERE login_id = ?", Long.class, loginId);
        chatId = customerChatService.start(customerId).chatId();
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM sanction WHERE customer_id = ?", customerId);
        jdbc.update("DELETE FROM violation WHERE customer_id = ?", customerId);
        jdbc.update("DELETE FROM message WHERE consultation_id = ?", chatId);
        jdbc.update("DELETE FROM consultation WHERE customer_id = ?", customerId);
        jdbc.update("DELETE FROM member WHERE member_id = ?", customerId);
    }

    @Test
    @DisplayName("CUS-06: 고객은 FAQ 20개를 문의 유형 순서로 받고, 답은 응답에 없다")
    void listFaqs() throws Exception {
        mockMvc.perform(get("/api/faqs").header("Authorization", token(customerId, "CUSTOMER")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(20))
            .andExpect(jsonPath("$.data[0].faqId").value(1))
            .andExpect(jsonPath("$.data[0].category").value("요금제"))
            .andExpect(jsonPath("$.data[4].question").value(BILLING_QUESTION))
            .andExpect(jsonPath("$.data[19].category").value("분실·명의"))
            .andExpect(jsonPath("$.data[0].answer").doesNotExist());
    }

    @Test
    @DisplayName("CUS-06·07: 로그인하지 않으면 401, 상담원이면 403")
    void onlyCustomer() throws Exception {
        mockMvc.perform(get("/api/faqs")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/faqs").header("Authorization", token(AGENT_ID, "AGENT")))
            .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/chats/" + chatId + "/faq-messages")
            .contentType(MediaType.APPLICATION_JSON).content("{\"faqId\": 5}")).andExpect(status().isUnauthorized());
        postFaq(token(AGENT_ID, "AGENT"), "{\"faqId\": 5}").andExpect(status().isForbidden());
        assertThat(messageCount()).isZero();
    }

    @Test
    @DisplayName("CUS-07: 질문과 답을 faq 테이블의 글 그대로 저장하고 돌려준다. 화면이 보낸 문장은 쓰지 않는다")
    void sendOverHttp() throws Exception {
        String answer = jdbc.queryForObject("SELECT answer FROM faq WHERE faq_id = 5", String.class);

        postFaq(token(customerId, "CUSTOMER"), "{\"faqId\": 5, \"content\": \"가짜 질문\", \"answer\": \"가짜 답\"}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.customerMessage.content").value(BILLING_QUESTION))
            .andExpect(jsonPath("$.data.botMessage.senderType").value("AI"))
            .andExpect(jsonPath("$.data.botMessage.content").value(answer))
            .andExpect(jsonPath("$.data.faqId").value(5));

        assertThat(jdbc.queryForList("""
            SELECT CONCAT_WS('|', sender_type, IFNULL(sender_id, '-'), IFNULL(faq_id, '-'), content)
            FROM message WHERE consultation_id = ? ORDER BY message_id
            """, String.class, chatId))
            .containsExactly("CUSTOMER|" + customerId + "|-|" + BILLING_QUESTION, "AI|-|5|" + answer);
        assertThat(jdbc.queryForObject("SELECT CONCAT(faq_id, inquiry_category, status) FROM consultation WHERE consultation_id = ?",
            String.class, chatId)).isEqualTo("5청구·환불AI_CHAT");
    }

    @Test
    @DisplayName("CUS-07: 없는 faqId 는 404, faqId 가 없으면 400 이고 아무것도 저장하지 않는다")
    void sendInvalidFaq() throws Exception {
        postFaq(token(customerId, "CUSTOMER"), "{\"faqId\": 999999}")
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("FAQ_NOT_FOUND"));
        postFaq(token(customerId, "CUSTOMER"), "{}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_INPUT"));
        assertThat(messageCount()).isZero();
    }

    @Test
    @DisplayName("CUS-07: 폭언으로 끝난 상담에는 남길 수 없고, 정지된 고객은 새 상담도 시작하지 못한다")
    void sendWhenSanctioned() {
        jdbc.update("UPDATE consultation SET status = 'TERMINATED', close_reason = 'ABUSE_AUTO' WHERE consultation_id = ?", chatId);
        jdbc.update("INSERT INTO violation (customer_id, consultation_id) VALUES (?, ?)", customerId, chatId);
        jdbc.update("""
            INSERT INTO sanction (customer_id, violation_id, suspend_days, start_at, end_at)
            SELECT customer_id, violation_id, 7, NOW(), NOW() + INTERVAL 7 DAY FROM violation WHERE customer_id = ?
            """, customerId);

        assertErrorCode(() -> faqMessageService.send(chatId, customerId, BILLING_FAQ), ErrorCode.CHAT_CLOSED);
        assertErrorCode(() -> customerChatService.start(customerId), ErrorCode.CUSTOMER_SANCTIONED);
        assertThat(messageCount()).isZero();
    }

    // 타이밍에 따라 겹치지 않을 수도 있어서 여러 번 돌린다
    @RepeatedTest(5)
    @DisplayName("CUS-07: 연속 클릭이 동시에 와도 질문과 답이 섞이지 않고 짝을 이뤄 저장된다")
    void concurrentClicks() throws Exception {
        runTogether(
            () -> faqMessageService.send(chatId, customerId, 5L),
            () -> faqMessageService.send(chatId, customerId, 13L),
            () -> faqMessageService.send(chatId, customerId, 5L));

        List<ChatHistoryResponseDTO> history = chatHistoryService.getChatHistory(chatId, customerId);
        assertThat(history).extracting(ChatHistoryResponseDTO::senderType)
            .containsExactly("CUSTOMER", "AI", "CUSTOMER", "AI", "CUSTOMER", "AI");
        for (int i = 0; i < history.size(); i += 2) {
            assertThat(jdbc.queryForObject("SELECT answer FROM faq WHERE question = ?", String.class, history.get(i).content()))
                .isEqualTo(history.get(i + 1).content());
        }
    }

    @RepeatedTest(5)
    @DisplayName("CUS-07: 상담원 연결과 겹치면 두 줄 모두 남거나 하나도 남지 않고, 상담은 대기열에 있다")
    void concurrentHandoff() throws Exception {
        runTogether(
            () -> {
                try {
                    faqMessageService.send(chatId, customerId, BILLING_FAQ);
                } catch (BusinessException e) {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CHAT_NOT_IN_BOT);
                }
            },
            () -> customerChatService.handoff(chatId, customerId));

        assertThat(messageCount()).isIn(0L, 2L);
        assertThat(jdbc.queryForObject("SELECT status FROM consultation WHERE consultation_id = ?", String.class, chatId))
            .isEqualTo("QUEUED");
    }

    @Test
    @DisplayName("반복 질문: 버튼으로 본 질문은 세지 않고, 직접 입력한 질문끼리만 비교한다")
    void buttonIsNotRepeatedQuestion() {
        faqMessageService.send(chatId, customerId, BILLING_FAQ);
        BotMessageResponseDTO first = botMessageService.send(chatId, customerId, BILLING_QUESTION);
        assertThat(first.handoffSuggested()).isFalse();

        faqMessageService.send(chatId, customerId, 13L);
        BotMessageResponseDTO second = botMessageService.send(chatId, customerId, BILLING_QUESTION);
        assertThat(second.handoffReason()).isEqualTo(HandoffReason.REPEATED_QUESTION);
    }

    @Test
    @DisplayName("상담원이 수락하면 버튼으로 본 질문과 답이 이전 AI 상담 내역에 보인다")
    void agentSeesButtonMessages() {
        faqMessageService.send(chatId, customerId, BILLING_FAQ);
        customerChatService.handoff(chatId, customerId);
        jdbc.update("UPDATE consultation SET status = 'IN_PROGRESS', agent_id = ?, accepted_at = NOW() + INTERVAL 1 SECOND "
            + "WHERE consultation_id = ?", AGENT_ID, chatId);

        assertThat(chatHistoryService.getAiMessages(chatId, AGENT_ID))
            .extracting(ChatHistoryResponseDTO::senderType).containsExactly("CUSTOMER", "AI");
    }

    @Test
    @DisplayName("버튼 답을 봤어도 대답 없이 끝나면 해결이 아니고, 문의 유형과 요약은 그 FAQ 다")
    void summaryAfterButton() {
        faqMessageService.send(chatId, customerId, BILLING_FAQ);
        customerChatService.cancel(chatId, customerId, null);

        assertThat(jdbc.queryForObject(
            "SELECT CONCAT_WS('|', result, inquiry_category, inquiry_summary) FROM consultation WHERE consultation_id = ?",
            String.class, chatId)).isEqualTo("UNRESOLVED|청구·환불|" + BILLING_QUESTION);
    }

    private String token(long memberId, String role) {
        return "Bearer " + jwtProvider.createToken(memberId, role);
    }

    private ResultActions postFaq(String token, String body) throws Exception {
        return mockMvc.perform(post("/api/chats/" + chatId + "/faq-messages")
            .header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long messageCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM message WHERE consultation_id = ?", Long.class, chatId);
    }

    private static void assertErrorCode(Runnable call, ErrorCode expected) {
        assertThatThrownBy(call::run).isInstanceOf(BusinessException.class).extracting("errorCode").isEqualTo(expected);
    }

    private static void runTogether(Runnable... tasks) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(tasks.length);
        try {
            List<Future<?>> results = Arrays.stream(tasks).<Future<?>>map(task -> pool.submit(() -> {
                start.await();
                task.run();
                return null;
            })).toList();
            start.countDown();
            for (Future<?> result : results) {
                result.get(10, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
