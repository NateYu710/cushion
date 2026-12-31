package com.cushion.moderation.filter;

import com.cushion.moderation.entity.AbuseStatus;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * schema.sql 의 금칙어 기본 데이터로 필터를 돌려 보는 테스트. DB 는 쓰지 않는다.
 * 금칙어나 예외 표현을 바꾸면 여기에 잡는 예와 안 잡는 예를 함께 넣는다.
 */
class BannedWordSeedTest {

    private static List<String> seedWords;
    private static AbuseFilter abuseFilter;

    @BeforeAll
    static void setUp() throws IOException {
        seedWords = readSeedWords();
        TextNormalizer textNormalizer = new TextNormalizer();
        List<String> normalized = seedWords.stream().map(textNormalizer::normalizeWord).distinct().toList();

        BannedWordCache bannedWordCache = mock(BannedWordCache.class);
        when(bannedWordCache.getWords()).thenReturn(normalized);
        abuseFilter = new AbuseFilter(bannedWordCache, textNormalizer);
    }

    private static List<String> readSeedWords() throws IOException {
        try (InputStream in = BannedWordSeedTest.class.getResourceAsStream("/db/schema.sql")) {
            String insert = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .filter(line -> line.startsWith("INSERT INTO `banned_word`"))
                    .findFirst().orElseThrow();
            return Pattern.compile("\\(\\d+,'([^']+)'").matcher(insert).results()
                    .map(match -> match.group(1)).toList();
        }
    }

    @Test
    @DisplayName("기본 금칙어는 정규화해도 겹치지 않고, 하나하나 모두 잡힌다")
    void everySeedWordIsDetected() {
        TextNormalizer textNormalizer = new TextNormalizer();

        assertThat(seedWords).hasSize(143);
        assertThat(seedWords.stream().map(textNormalizer::normalizeWord)).doesNotHaveDuplicates();
        assertThat(seedWords).allSatisfy(word ->
                assertThat(abuseFilter.filter(word).maskedContent()).isEqualTo("***"));
    }

    @ParameterizedTest
    @CsvSource({
            // 한국어
            "시!발 뭐 하자는 거야, *** 뭐 하자는 거야",
            "야 이 개!새!끼야, 야 이 ***야",
            "ㅅ ㅂ 뭐야, *** 뭐야",
            "씨발 급해요, *** 급해요",
            "이미친놈아, 이***아",
            "이 병신년아, 이 ***년아",
            "병신 고객센터, *** 고객센터",
            "뻐큐나 먹어, ***나 먹어",
            // 영어
            "FUCK you, *** you",
            "fuck이네, ***이네",
            "진짜shit!, 진짜***!",
            "ssibal 뭐야, *** 뭐야",
            // 일본어 (히라가나와 가타카나 표기 모두)
            "早く死ね, 早く***",
            "死ねバカ, ***バカ",
            "クソ野郎が, ***が",
            "くそ野郎が, ***が",
            "クソッタレ, ***",
            "バカヤロウ, ***",
            // 중국어 (간체와 번체)
            "你是傻逼吗, 你是***吗",
            "操!你!妈, ***",
            "操你媽, ***",
            "你這個賤人, 你這個***",
            "你脑残啊, 你***啊"
    })
    @DisplayName("언어마다 욕설을 잡아 가린다")
    void abuseIsMasked(String message, String masked) {
        var result = abuseFilter.filter(message);

        assertThat(result.abuseStatus()).isEqualTo(AbuseStatus.ABUSIVE);
        assertThat(result.maskedContent()).isEqualTo(masked);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // 한국어
            "유심 다시 발급해 주세요", "즉시 발급되나요", "일시 발생한 오류", "동시 발신", "임시 발급",
            "김민수씨 발급", "김민수씨 발신번호", "표시 발신번호", "몇 시 발송인가요",
            "해지 시 발생하는 위약금이 얼마예요?", "가입 시 발급받은 카드", "접속 이슈 발생했어요",
            "중고폰을 다시 팔 수 있나요", "김민수씨 벌써 처리됐나요",
            "영향을 미친 건가요", "두 개 같이 신청할게요", "아이가 졸라서 샀어요", "3개년 약정", "1등 신청",
            "질병 신고", "감염병 신고", "전염병", "간병 신청", "병신년에 가입했어요",
            "와이파이존 나가면 끊겨요", "또 라이브가 끊겨요", "시즌 맘 충전",
            "가입해야 동의가 되나요", "버튼을 눌러야 동작하나요", "건강 간식", "나갈 보증금", "조건만 남았어요",
            "보지 못했어요", "잠을 자지 못했어요", "사용자 위치", "다시 바꿔 주세요",
            "몇 시 발표인가요", "두 개 새끼줄", "새끼 손가락", "퍽 유용해요", "김민수씨 벌금", "한강 간 날",
            // 한국어 (흔히 붙여 쓰는 말)
            "즉시발급되나요", "일시발생한 오류", "동시발신", "임시발급", "수시발송", "다시발송해주세요",
            "표시발신번호", "김민수씨발급", "오후5시발송", "해지시발생하는위약금", "가입시발급받은카드",
            "출시발표", "시발점", "시발역", "이슈발생", "다시팔수있나요",
            "질병신고", "감염병신고", "전염병", "간병신청", "병신년에", "새끼손가락", "이미친구예요",
            "맘충전", "한남충전소", "가입해야동의되나요", "건강간식", "유니섹스",
            // 띄어 쓴 욕설 (금칙어로는 잡지 않는 한계. AI 판정이 맡을 예정)
            "시 발", "병 신", "死 ね", "操 你 妈",
            // 영어
            "class", "password를 잊었어요", "Essex", "assistant", "Scunthorpe", "his hit song", "dictionary",
            // 일본어
            "明日までにしねばならないことがあります", "必死ねえ", "契約者が死ねば契約はどうなりますか",
            "ユニセックスの服", "パチンコ", "キッチンコンロ", "サブスクを解約したい", "ファックスで送ります",
            "行きちがいがありました", "基地外のエリア", "料金を教えてください",
            // 중국어
            "妈妈的手机", "他妈的手机坏了", "过去死机过", "电脑残留文件", "電腦殘留檔案", "不分贵贱人人平等",
            "出口交通", "我想查询话费", "請問怎麼解約"
    })
    @DisplayName("언어마다 정상 문장은 그대로 둔다 (오탐 방지)")
    void normalSentenceIsUnchanged(String message) {
        var result = abuseFilter.filter(message);

        assertThat(result.abuseStatus()).isEqualTo(AbuseStatus.NORMAL);
        assertThat(result.maskedContent()).isEqualTo(message);
    }
}
