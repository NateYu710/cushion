package com.cushion.chat.service;

import com.cushion.auth.jwt.JwtProvider;
import com.cushion.common.exception.BusinessException;
import com.cushion.common.exception.ErrorCode;
import com.cushion.dashboard.DashboardRepository;
import com.cushion.dashboard.DashboardRows.CloseTypeRow;
import com.cushion.history.summary.ConsultationSummaryGenerator;
import jakarta.servlet.Filter;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CUS-04 로 받은 고객의 대답이 요약(INT-01)과 대시보드(HIS-07)까지 같은 값으로 가는지 실제 MySQL 로 확인한다.
 *
 * DB 가 필요하므로 DB_USERNAME 환경 변수가 있을 때만 실행한다 (평소 ./gradlew test 에서는 건너뜀).
 * 테스트용 고객·상담을 새로 만들고, 끝나면 만든 행을 모두 지운다. 시드 데이터는 읽기만 한다.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "DB_USERNAME", matches = ".+")
class ChatResolutionDbTest {

    private static final long BILLING_FAQ = 5L;

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private CustomerChatService customerChatService;

    @Autowired
    private FaqMessageService faqMessageService;

    @Autowired
    private BotMessageService botMessageService;

    @Autowired
    private DashboardRepository dashboardRepository;

    @Autowired
    private JwtProvider jwtProvider;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoSpyBean
    private ConsultationSummaryGenerator summaryGenerator;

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
        String loginId = "it-res-" + UUID.randomUUID().toString().substring(0, 8);
        jdbc.update("""
            INSERT INTO member (login_id, password, name, role, status)
            VALUES (?, 'x', '해결테스트', 'CUSTOMER', 'ACTIVE')
            """, loginId);
        customerId = jdbc.queryForObject("SELECT member_id FROM member WHERE login_id = ?", Long.class, loginId);
        chatId = customerChatService.start(customerId).chatId();
        faqMessageService.send(chatId, customerId, BILLING_FAQ);   // FAQ 를 봤다는 것만으로는 해결이 아니다
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM message WHERE consultation_id IN (SELECT consultation_id FROM consultation WHERE customer_id = ?)", customerId);
        jdbc.update("DELETE FROM consultation WHERE customer_id = ?", customerId);
        jdbc.update("DELETE FROM member WHERE member_id = ?", customerId);
    }

    @Test
    @DisplayName("해결됐어요: CLOSED·RESOLVED 이고 요약이 덮어쓰지 않는다. 챗봇 해결률의 분모와 분자가 함께 는다")
    void resolved() throws Exception {
        CloseTypeRow before = closeTypes();

        cancelOverHttp("{\"resolved\": true}");

        assertThat(row()).isEqualTo("CLOSED|NORMAL|RESOLVED|AI 응대 → 고객 종료");
        assertDashboardIncrease(before, 1, 1, 1);
    }

    @Test
    @DisplayName("아직이에요: CLOSED·UNRESOLVED. 챗봇 해결률의 분모만 는다")
    void unresolved() throws Exception {
        CloseTypeRow before = closeTypes();

        cancelOverHttp("{\"resolved\": false}");

        assertThat(row()).isEqualTo("CLOSED|NORMAL|UNRESOLVED|AI 응대 → 고객 종료");
        assertDashboardIncrease(before, 1, 1, 0);
    }

    @Test
    @DisplayName("대답 없이(본문 없음, 빈 본문) 끝나면 FAQ 를 봤어도 UNRESOLVED")
    void noAnswer() throws Exception {
        cancelOverHttp(null);
        assertThat(row()).startsWith("CLOSED|NORMAL|UNRESOLVED|");

        chatId = customerChatService.start(customerId).chatId();
        cancelOverHttp("{}");
        assertThat(row()).startsWith("CLOSED|NORMAL|UNRESOLVED|");
    }

    @Test
    @DisplayName("대답 형식이 틀리면 400 이고 상담은 그대로다")
    void invalidAnswer() throws Exception {
        mockMvc.perform(cancelRequest("{\"resolved\": \"글쎄요\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_INPUT"));
        assertThat(row()).isEqualTo("AI_CHAT|-|-|-");
    }

    @Test
    @DisplayName("요약이 실패해도 고객의 대답은 남는다")
    void answerSurvivesSummaryFailure() {
        doThrow(new IllegalStateException("요약 실패")).when(summaryGenerator).generate(any());

        customerChatService.cancel(chatId, customerId, true);

        assertThat(row()).isEqualTo("CLOSED|NORMAL|RESOLVED|요약 없음");
    }

    @Test
    @DisplayName("대기 취소는 전과 같이 UNRESOLVED 이고, 챗봇 해결률의 분모에만 들어간다")
    void queueCancel() {
        CloseTypeRow before = closeTypes();
        customerChatService.handoff(chatId, customerId);

        customerChatService.cancel(chatId, customerId, null);

        assertThat(row()).startsWith("CLOSED|QUEUE_CANCEL|UNRESOLVED|");
        assertDashboardIncrease(before, 0, 1, 0);
    }

    @Test
    @DisplayName("챗봇 해결률: FAQ 답을 본 뒤 상담원에게 넘어가 끝나면, 결과가 해결이어도 분모에만 들어간다")
    void answeredThenAgent() {
        CloseTypeRow before = closeTypes();
        customerChatService.handoff(chatId, customerId);

        closeByAgent();

        assertDashboardIncrease(before, 0, 1, 0);
    }

    @Test
    @DisplayName("챗봇 해결률: 챗봇 답 없이 해결됐다고만 답하면 분모와 분자에서 빠지고, 답은 상담에 남는다")
    void resolvedWithoutAnswer() {
        startWithoutAnswer();
        CloseTypeRow before = closeTypes();

        customerChatService.cancel(chatId, customerId, true);

        assertThat(row()).startsWith("CLOSED|NORMAL|RESOLVED|");
        assertDashboardIncrease(before, 1, 0, 0);
    }

    @Test
    @DisplayName("챗봇 해결률: 챗봇 답 없이 바로 상담원에게 연결되어 끝나면 빠진다")
    void agentWithoutAnswer() {
        startWithoutAnswer();
        CloseTypeRow before = closeTypes();
        customerChatService.handoff(chatId, customerId);

        closeByAgent();

        assertDashboardIncrease(before, 0, 0, 0);
    }

    @Test
    @DisplayName("챗봇 해결률: 직접 입력한 질문은 FAQ 로 답했을 때만 세고, 상담원 연결 안내만 받으면 빠진다")
    void typedQuestion() {
        startWithoutAnswer();
        CloseTypeRow before = closeTypes();
        botMessageService.send(chatId, customerId, "요금은 언제 빠져나가요?");
        customerChatService.cancel(chatId, customerId, true);
        assertDashboardIncrease(before, 1, 1, 1);

        chatId = customerChatService.start(customerId).chatId();
        before = closeTypes();
        botMessageService.send(chatId, customerId, "요금은 언제 빠져나가요? 상담원 연결해 주세요");
        customerChatService.cancel(chatId, customerId, true);
        assertDashboardIncrease(before, 1, 0, 0);
    }

    @Test
    @DisplayName("챗봇 해결률: 정책 문서를 근거로 한 AI 답(source_doc)도 센다")
    void answeredFromPolicyDocument() {
        startWithoutAnswer();
        CloseTypeRow before = closeTypes();
        jdbc.update("INSERT INTO message (consultation_id, sender_type, content, source_doc) VALUES (?, 'AI', '답', '청구와 환불')", chatId);

        customerChatService.cancel(chatId, customerId, true);

        assertDashboardIncrease(before, 1, 1, 1);
    }

    @Test
    @DisplayName("챗봇 해결률: 챗봇 답을 받은 상담이 기간에 없으면 분모는 0 이다")
    void noClosedChat() {
        LocalDateTime past = LocalDateTime.of(2020, 1, 1, 0, 0);
        CloseTypeRow row = dashboardRepository.closeTypes(past, past.plusDays(1));

        assertThat(toLong(row.getChatbotAnsweredCount())).isZero();
        assertThat(toLong(row.getChatbotResolvedCount())).isZero();
    }

    // 타이밍에 따라 겹치지 않을 수도 있어서 여러 번 돌린다
    @RepeatedTest(10)
    @DisplayName("종료와 상담원 연결이 겹치면 한쪽만 성공한다")
    void concurrentCancelAndHandoff() throws Exception {
        List<ErrorCode> errors = runTogether(
            () -> customerChatService.cancel(chatId, customerId, true),
            () -> customerChatService.handoff(chatId, customerId));

        if (row().startsWith("QUEUED")) {
            assertThat(errors).containsExactly(ErrorCode.CHAT_NOT_IN_BOT, null);
            assertThat(row()).isEqualTo("QUEUED|-|-|-");
        } else {
            assertThat(errors).containsExactly(null, ErrorCode.CHAT_CLOSED);
            assertThat(row()).startsWith("CLOSED|NORMAL|RESOLVED|");
            assertThat(jdbc.queryForObject("SELECT queued_at FROM consultation WHERE consultation_id = ?",
                LocalDateTime.class, chatId)).isNull();
        }
    }

    @RepeatedTest(10)
    @DisplayName("종료가 두 번 겹쳐도 둘 다 오류가 아니고, 먼저 처리된 대답이 남는다")
    void concurrentCancels() throws Exception {
        List<ErrorCode> errors = runTogether(
            () -> customerChatService.cancel(chatId, customerId, true),
            () -> customerChatService.cancel(chatId, customerId, false));
        assertThat(errors).containsExactly(null, null);
        String first = row();
        assertThat(first).matches("CLOSED\\|NORMAL\\|(RESOLVED|UNRESOLVED)\\|AI 응대 → 고객 종료");

        customerChatService.cancel(chatId, customerId, !first.contains("|RESOLVED|"));
        assertThat(row()).isEqualTo(first);
    }

    private void cancelOverHttp(String body) throws Exception {
        mockMvc.perform(cancelRequest(body))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CLOSED"));
    }

    private MockHttpServletRequestBuilder cancelRequest(String body) {
        MockHttpServletRequestBuilder request = patch("/api/chats/" + chatId + "/cancel")
            .header("Authorization", "Bearer " + jwtProvider.createToken(customerId, "CUSTOMER"));
        return body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private String row() {
        return jdbc.queryForObject("""
            SELECT CONCAT_WS('|', status, IFNULL(close_reason, '-'), IFNULL(result, '-'), IFNULL(process_summary, '-'))
            FROM consultation WHERE consultation_id = ?
            """, String.class, chatId);
    }

    private CloseTypeRow closeTypes() {
        LocalDateTime now = LocalDateTime.now();
        return dashboardRepository.closeTypes(now.minusDays(1), now.plusDays(1));
    }

    // 종료 유형의 챗봇 응대 종료, 챗봇 해결률의 분모와 분자가 얼마나 늘었는지. 종료 상담은 한 건 늘어야 한다
    private void assertDashboardIncrease(CloseTypeRow before, long aiClosed, long answered, long resolved) {
        CloseTypeRow after = closeTypes();
        assertThat(toLong(after.getAiClosedCount()) - toLong(before.getAiClosedCount())).isEqualTo(aiClosed);
        assertThat(toLong(after.getChatbotAnsweredCount()) - toLong(before.getChatbotAnsweredCount())).isEqualTo(answered);
        assertThat(toLong(after.getChatbotResolvedCount()) - toLong(before.getChatbotResolvedCount())).isEqualTo(resolved);
        assertThat(toLong(after.getTotalClosedCount()) - toLong(before.getTotalClosedCount())).isEqualTo(1);
    }

    // 인사말만 있고 챗봇 답은 없는 새 상담
    private void startWithoutAnswer() {
        customerChatService.cancel(chatId, customerId, null);
        chatId = customerChatService.start(customerId).chatId();
        jdbc.update("INSERT INTO message (consultation_id, sender_type, content) VALUES (?, 'AI', '안녕하세요, AI 상담입니다.')", chatId);
    }

    private void closeByAgent() {
        jdbc.update("""
            UPDATE consultation SET status = 'CLOSED', agent_id = 5, accepted_at = NOW(), closed_at = NOW(),
                   closed_by = 'AGENT', close_reason = 'NORMAL', result = 'RESOLVED' WHERE consultation_id = ?
            """, chatId);
    }

    private static long toLong(Number n) {
        return n == null ? 0 : n.longValue();
    }

    // 동시에 실행하고 요청마다 errorCode 를 준다. 성공이면 null
    private static List<ErrorCode> runTogether(Callable<?> first, Callable<?> second) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<ErrorCode>> futures = Stream.of(first, second)
                .map(task -> pool.submit(() -> {
                    start.await();
                    try {
                        task.call();
                        return (ErrorCode) null;
                    } catch (BusinessException e) {
                        return e.getErrorCode();
                    }
                })).toList();
            start.countDown();
            List<ErrorCode> errors = new ArrayList<>();
            for (Future<ErrorCode> future : futures) {
                errors.add(future.get(10, TimeUnit.SECONDS));
            }
            return errors;
        } finally {
            pool.shutdownNow();
        }
    }
}
