package com.cushion.moderation.filter;

import com.cushion.moderation.dto.AbuseFilterResult;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 금칙어 규칙 기반 폭언 필터 (REQ-014, REQ-015).
 *
 * 상담 상태(IN_PROGRESS)·발신자(고객) 검사는 호출부(ChatService)가 한다. 여기서는 문장만 본다.
 * 메시지·원문 저장(message, abuse_log)은 D3 이슈 범위.
 */
@Component
public class AbuseFilter {

    private static final String MASK = "***";

    /**
     * 오탐 방지용 예외 표현. 띄어쓰기 없이 적는다. (정규화는 생성자에서 한다)
     * 공백을 지우면 「다시 발송」 → 「다시발송」 이 되어 「시발」이 잡히는 문제를 막는다.
     * 금칙어가 이 표현 안에 완전히 들어가 있으면 무시한다.
     *
     * 새 예외를 넣을 땐 너무 짧게 잡아 진짜 욕설까지 통과시키지 않는지 AbuseFilterTest 에서 확인한다.
     * 예) 「병신년」은 「병신년아」까지, 「병신고」는 「병신 고객센터」까지 통과시키므로 뒤나 앞 글자를 더 적는다.
     */
    private static final List<String> ALLOWED_PHRASES = List.of(
            // 시발, 씨발, 슈발, 시팔, 씨벌
            "다시발", "즉시발", "일시발", "동시발", "임시발", "수시발", "표시발",
            "시발점", "시발역", "출시발표",
            "시발송", "시발행",                                       // 5시 발송, 가입 시 발행
            "시발생하", "시발생한", "시발생할", "시발생합", "시발생했", "시발생되",   // 해지 시 발생하는
            "시발급받", "시발급되", "시발급비",                         // 가입 시 발급받은
            "시발신번호", "시발신자", "씨발신번호", "씨발신자",
            "씨발급", "씨발송", "날씨발표",                            // 김민수씨 발급
            "이슈발생", "다시팔", "혹시팔", "역시팔", "씨벌써", "씨벌금",
            // 병신, 빙신, 염병
            "질병신고", "염병신고", "병신청", "결빙신고",
            "병신년에", "병신년도", "병신년생",                         // 병신년(丙申年)
            "전염병", "감염병",
            // 그 밖의 한국어
            "새끼손가락", "새끼발가락",
            "이미친구",                                              // 이미 친구 (「이미친」으로 줄이면 「이 미친 ~」까지 통과하므로 금지)
            "파이존나",                                              // 와이파이존 나가면
            "또라이브", "또라이트", "또라이선스",                       // 또 라이브
            "맘충전", "맘충분", "한남충전",
            "야동의", "야동일", "야동시", "야동안", "야동작", "야동네", "야동생",   // 가입해야 동의, 눌러야 동작
            "건강간", "수강간", "한강간",
            "갈보조", "갈보증", "갈보험",                              // 나갈 보증금
            "조건만남은", "조건만남았", "조건만남아",
            "퍽유용", "유니섹스", "에섹스", "서섹스",
            // 일본어
            "必死ね", "死ねない", "死ねば契約", "死ねば解約",
            "ユニセックス", "エセックス", "サセックス", "ミドルセックス",
            // 중국어 (간체, 번체)
            "电脑残", "電腦殘", "脑残疾", "腦殘疾", "脑残留", "腦殘留",   // 电脑残留文件
            "贵贱人", "貴賤人",                                       // 不分贵贱人人平等
            "鸡巴西", "雞巴西", "鸡巴士", "雞巴士"
    );

    private final BannedWordCache bannedWordCache;
    private final TextNormalizer textNormalizer;
    private final List<String> allowedPhrases;   // 정규화된 예외 표현

    public AbuseFilter(BannedWordCache bannedWordCache, TextNormalizer textNormalizer) {
        this.bannedWordCache = bannedWordCache;
        this.textNormalizer = textNormalizer;
        this.allowedPhrases = ALLOWED_PHRASES.stream().map(textNormalizer::normalizeWord).toList();
    }

    public AbuseFilterResult filter(String content) {
        if (content == null) {
            throw new IllegalArgumentException("content must not be null");
        }
        if (content.isBlank()) {
            return AbuseFilterResult.normal(content);   // 빈 메시지 거부는 호출부 책임 (INVALID_MESSAGE)
        }

        NormalizedText normalized = textNormalizer.normalize(content);
        List<int[]> ranges = findBannedRanges(content, normalized);

        if (ranges.isEmpty()) {
            return AbuseFilterResult.normal(content);
        }
        return AbuseFilterResult.abusive(mask(content, normalized, mergeRanges(ranges)));
    }

    /**
     * 정규화 문자열에서 금칙어가 나타나는 모든 구간 [start, end) 를 찾는다.
     * 한글·일본어·중국어는 부분 일치로, 영문자로만 된 금칙어는 원문의 단어 전체가 같을 때만 잡는다.
     */
    private List<int[]> findBannedRanges(String content, NormalizedText normalized) {
        String text = normalized.text();
        List<int[]> ranges = new ArrayList<>();
        for (String word : bannedWordCache.getWords()) {
            boolean latinWord = word.chars().allMatch(AbuseFilter::isLatinLetter);
            int start = text.indexOf(word);
            while (start != -1) {
                int end = start + word.length();
                boolean matched = !latinWord || isWholeWord(content, normalized.originalIndex(), start, end);
                if (matched && !isInsideAllowedPhrase(text, start, end)) {
                    ranges.add(new int[]{start, end});
                }
                start = text.indexOf(word, start + 1);
            }
        }
        return ranges;
    }

    /**
     * 정규화 구간 [start, end) 가 원문에서 영어 단어 하나와 정확히 같은가?
     * 앞뒤에 영문자가 붙어 있으면 다른 단어다. (class, password, Essex)
     * 한글·숫자·기호는 단어의 끝으로 본다. 그래서 「fuck이네」는 잡힌다.
     */
    private boolean isWholeWord(String content, int[] originalIndex, int start, int end) {
        int first = originalIndex[start];
        int last = originalIndex[end - 1];
        if (last - first != end - start - 1) {
            return false;   // 원문에서 떨어져 있던 글자들 (예: "is his hit" 의 s·hit)
        }
        boolean startsWord = first == 0 || !isLatinLetter(content.charAt(first - 1));
        boolean endsWord = last == content.length() - 1 || !isLatinLetter(content.charAt(last + 1));
        return startsWord && endsWord;
    }

    private static boolean isLatinLetter(int c) {
        return Character.isLetter(c) && Character.UnicodeScript.of(c) == Character.UnicodeScript.LATIN;
    }

    /**
     * [start, end) 가 예외 표현 안에 완전히 들어가 있는가?
     */
    private boolean isInsideAllowedPhrase(String text, int start, int end) {
        for (String phrase : allowedPhrases) {
            int p = text.indexOf(phrase);
            while (p != -1) {
                if (p <= start && end <= p + phrase.length()) {
                    return true;
                }
                p = text.indexOf(phrase, p + 1);
            }
        }
        return false;
    }

    /**
     * 겹치거나 맞닿은 구간을 하나로 합친다.
     * 예) 「개새끼」 [0,3) 와 「새끼」 [1,3) → [0,3) 하나
     *     [0,2) 와 [2,4) → [0,4) 하나 (*** 가 두 번 붙지 않게)
     */
    private List<int[]> mergeRanges(List<int[]> ranges) {
        ranges.sort(Comparator.comparingInt(r -> r[0]));   // 시작 위치 순으로 정렬

        List<int[]> merged = new ArrayList<>();
        for (int[] range : ranges) {
            // 첫 구간이거나, 마지막 구간과 떨어져 있으면 → 새 구간으로 추가
            if (merged.isEmpty() || merged.get(merged.size() - 1)[1] < range[0]) {
                merged.add(range);
                continue;
            }
            // 겹치거나 맞닿음 → 마지막 구간의 end 를 둘 중 큰 값으로 늘림
            int[] last = merged.get(merged.size() - 1);
            last[1] = Math.max(last[1], range[1]);
        }
        return merged;
    }

    /**
     * 정규화 기준 구간을 원문 기준 구간으로 바꿔 *** 로 치환한다.
     */
    private String mask(String content, NormalizedText normalized, List<int[]> merged) {
        int[] originalIndex = normalized.originalIndex();
        StringBuilder masked = new StringBuilder(content);

        // 뒤 구간부터 치환해야 앞 구간의 원문 인덱스가 밀리지 않는다
        for (int i = merged.size() - 1; i >= 0; i--) {
            int[] range = merged.get(i);

            // 정규화 구간 [range[0], range[1]) → 원문 구간 [originalStart, originalEnd)
            //   예) 원문 "ㅆ!발" → 정규화 "ㅆ발", originalIndex [0, 2], range [0, 2)
            //       originalStart = 0, originalEnd = 3  (마지막 글자 「발」의 원문 위치 2 + 1)
            //   range[1] 은 「끝 다음」 위치라서 마지막 글자(range[1] - 1)의 원문 위치에 1 을 더한다.
            int originalStart = originalIndex[range[0]];
            int originalEnd = originalIndex[range[1] - 1] + 1;

            masked.replace(originalStart, originalEnd, MASK);
        }
        return masked.toString();
    }
}
