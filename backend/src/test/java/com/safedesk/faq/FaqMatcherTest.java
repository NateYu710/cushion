package com.safedesk.faq;

import com.safedesk.faq.dto.FaqKeywordRow;
import com.safedesk.faq.dto.FaqMatch;
import com.safedesk.faq.repository.FaqKeywordRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * DB 없이 도는 단위 테스트. 키워드는 schema.sql 시드 일부를 그대로 쓴다.
 */
class FaqMatcherTest {

    private FaqKeywordRepository repository;
    private FaqMatcher faqMatcher;

    @BeforeEach
    void setUp() {
        repository = mock(FaqKeywordRepository.class);
        when(repository.findAllRows()).thenReturn(List.of(
                // 1 요금제: 요금제 종류
                row(1L, "요금제", "요금제종류"), row(1L, "요금제", "싼요금제"), row(1L, "요금제", "플러스"),
                // 4 요금제: 데이터를 다 썼을 때
                row(4L, "요금제", "데이터다쓰"), row(4L, "요금제", "다쓰면"),
                // 5 청구·환불: 납부일
                row(5L, "청구·환불", "납부일"), row(5L, "청구·환불", "언제빠져나"),
                // 7 청구·환불: 연체료
                row(7L, "청구·환불", "연체"), row(7L, "청구·환불", "연체료"),
                // 17 분실·명의: 분실 신고
                row(17L, "분실·명의", "분실"), row(17L, "분실·명의", "잃어버")
        ));
        faqMatcher = new FaqMatcher(repository);
    }

    @Test
    @DisplayName("띄어쓰기가 있어도 공백을 지우고 키워드를 찾는다")
    void ignoresWhitespace() {
        Optional<FaqMatch> result = faqMatcher.match("요금제 종류 알려주세요");

        assertThat(result).isPresent();
        assertThat(result.get().faqId()).isEqualTo(1L);
        assertThat(result.get().category()).isEqualTo("요금제");
        assertThat(result.get().question()).isEqualTo("question-1");
        assertThat(result.get().answer()).isEqualTo("answer-1");
    }

    @Test
    @DisplayName("포함된 키워드 글자 수 합이 가장 큰 FAQ 를 고른다")
    void picksHighestScore() {
        // FAQ 4: 데이터다쓰(5) + 다쓰면(3) = 8 / FAQ 1: 플러스(3) = 3
        Optional<FaqMatch> result = faqMatcher.match("플러스인데 데이터 다 쓰면 어떻게 돼요");

        assertThat(result).get().extracting(FaqMatch::faqId, FaqMatch::score).containsExactly(4L, 8);
    }

    @Test
    @DisplayName("점수가 같으면 faq_id 가 작은 FAQ 를 고른다")
    void tieBreaksBySmallerFaqId() {
        // FAQ 1: 플러스(3) / FAQ 5: 납부일(3)
        Optional<FaqMatch> result = faqMatcher.match("납부일이랑 플러스 알려주세요");

        assertThat(result).get().extracting(FaqMatch::faqId).isEqualTo(1L);
    }

    @Test
    @DisplayName("맞는 키워드가 없으면 매칭 없음")
    void noMatch() {
        assertThat(faqMatcher.match("오늘 날씨 어때요")).isEmpty();
        assertThat(faqMatcher.findCategory("오늘 날씨 어때요")).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\n\t"})
    @DisplayName("빈 문장은 DB 를 보지 않고 매칭 없음")
    void blankText(String text) {
        assertThat(faqMatcher.match(text)).isEmpty();
        assertThat(faqMatcher.findCategory(text)).isNull();
    }

    @Test
    @DisplayName("findCategory 는 매칭된 FAQ 의 문의 유형을 돌려준다")
    void findCategory() {
        assertThat(faqMatcher.findCategory("지하철에서 휴대폰을 잃어버렸어요")).isEqualTo("분실·명의");
        assertThat(faqMatcher.findCategory("연체료가 얼마예요")).isEqualTo("청구·환불");
    }

    private static FaqKeywordRow row(Long faqId, String category, String keyword) {
        return new FaqKeywordRow(faqId, category, "question-" + faqId, "answer-" + faqId, keyword);
    }
}
