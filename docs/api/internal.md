# API 명세서 — 내부 이벤트·연동

[← API 명세서 목차](README.md)

| API ID | Method | URL | 기능명 | 분류 | 인증 | 상태 | 담당자 | 비고 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| INT-01 | EVENT | `ConsultationClosedEvent` | 상담 요약 생성 | 내부 | 불필요(서버 내부) | 작성완료 | 유능한 |  |
| INT-02 | INTERNAL | `AiGateway.reply()` | AI 게이트웨이 | 내부 | 불필요(서버 내부) | 작성완료 | 심소민 | 타임아웃 10초·mock |

---

## INT-01 상담 요약 생성

### 기본 정보

| 항목 | 내용 |
| --- | --- |
| API ID | INT-01 |
| 기능 | 상담 요약 생성 |
| Method | 내부 이벤트 (HTTP 아님) |
| URL | ConsultationClosedEvent → ConsultationSummaryService.summarize() |
| 사용 화면 | 없음 (결과는 HIS-01·03·04·06에서 조회) |
| 호출 시점 | 상담 상태가 CLOSED 또는 TERMINATED로 바뀐 트랜잭션이 커밋된 직후 |
| 인증 필요 | 아니오 (서버 내부 호출) |
| 설명 | 요약 템플릿으로 CONSULTATION의 inquiry_category, inquiry_summary, process_summary, result를 채운다. 종료를 처리하는 쪽(심소민·정혜영·한수민)은 이벤트만 발행한다. (REQ-029) |

### 호출 방법

```java
// 종료 처리 담당이 상태 변경 트랜잭션 안에서 발행
publisher.publishEvent(new ConsultationClosedEvent(consultationId));

// 유능한: 커밋 후에만 실행되므로 요약이 실패해도 종료는 되돌리지 않는다
@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
public void onClosed(ConsultationClosedEvent event) {
    consultationSummaryService.summarize(event.consultationId());
}
```

### 저장 규칙

| 저장 컬럼 | 템플릿 규칙 |
| --- | --- |
| inquiry_category | 상담 중 저장된 값(CUS-02 6단계). 없으면 "기타" |
| inquiry_summary | `faq_id`가 가리키는 FAQ의 대표 질문(100자 넘으면 자름). 없으면 첫 고객 메시지 앞 50자 + "…". AI 상담 중 메시지는 가리지 않고 저장되므로 폭언이 섞일 수 있다. 이미 값이 있으면 그대로 둔다 |
| process_summary | "AI 응대" → (queued_at 있으면) "상담원 연결 요청" → (accepted_at 있으면) "상담원 상담" → 종료 문구. 폭언이 있으면 "(폭언 감지 N회)" 추가 |
| result | TERMINATED → TERMINATED / 대기 취소 → UNRESOLVED / AI 단독 종료: `faq_id` 있음 → RESOLVED, 없음 → UNRESOLVED / 상담원 정상 종료 → RESOLVED |

종료 문구

| close_reason | closed_by | 종료 문구 |
| --- | --- | --- |
| NORMAL | CUSTOMER | 고객 종료 |
| NORMAL | AGENT | 상담원 종료 |
| QUEUE_CANCEL | CUSTOMER | 대기 중 취소 |
| ABUSE_AUTO | SYSTEM | 반복 폭언으로 자동 종료 |
| ABUSE_MANUAL | AGENT | 폭언으로 상담원 종료 |

예: "AI 응대 → 상담원 연결 요청 → 상담원 상담 → 반복 폭언으로 자동 종료 (폭언 감지 2회)"

### 예외 상황

| 상황 | 처리 |
| --- | --- |
| 요약 중 예외 발생 | inquiry_summary·process_summary에 "요약 없음" 저장. 상담 상태는 이미 커밋되어 영향 없음 (NFR-006) |
| 같은 이벤트가 두 번 수신 | process_summary가 이미 있으면 아무것도 하지 않음 |
| 상담이 없거나 종료 상태가 아님 | 저장하지 않고 경고 로그만 남김 (NFR-009) |

**예정:** Cushion에서도 요약은 템플릿으로 만들고, AI 요약은 나중에 넣는다. `inquiry_summary`는 상담원 연결 때 문의 카드의 요청으로 먼저 채워지고, 종료할 때는 그 값을 그대로 쓴다. 폭언 횟수에 AI 상담 중 폭언을 넣을지는 구현할 때 정한다.

---

## INT-02 AI 게이트웨이

### 기본 정보

| 항목 | 내용 |
| --- | --- |
| API ID | INT-02 |
| 기능 | AI 게이트웨이 |
| Method | 내부 호출 (HTTP 아님) |
| URL | AiGateway.reply() |
| 사용 화면 | 없음 (CUS-02의 답변으로 나타남) |
| 호출 시점 | CUS-02에서 고객 메시지마다 (상담원 연결을 먼저 제안하는 경우는 빼고) |
| 인증 필요 | 아니오 (서버 내부 호출) |
| 설명 | 모든 AI 호출을 한 곳에서 처리한다. 타임아웃 10초, 목업 모드, 호출 결과 로그를 여기서 맡고, 실패는 예외 대신 결과값으로 돌려준다. 실패 시 대응은 호출하는 기능이 정한다. (NFR-006, 010, 014) |

### 호출 방법

```java
public interface AiGateway {
    AiResult reply(AiReplyRequest request);       // 1차 응대 (CUS-02)
}

public record AiResult(
        boolean success,
        String content,
        Long faqId,
        long latencyMs,
        AiFailureType failureType  // TIMEOUT, ERROR / 성공 시 null
) {}

// 호출하는 쪽: 실패도 값으로 받으므로 try-catch 없이 분기한다
AiResult result = aiGateway.reply(request);
if (!result.success()) {
    return faqMatcher.match(content);  // FAQ 대체
}
```

```yaml
ai:
  timeout-ms: 10000
  mock:
    mode: NORMAL   # NORMAL | DELAY | ERROR
```

### FAQ 시드 데이터와 키워드 매칭

목업 응답과 FAQ 대체 답변(CUS-02 5단계)이 같이 쓰는 규칙이다.

| 항목 | 내용 |
| --- | --- |
| 위치 | `schema.sql`의 `faq` 30건, `faq_keyword` 194건 (원천: AI Hub「민원(콜센터) 질의응답」 다산콜센터, 대화를 FAQ로 재작성) |
| 컬럼 | `faq`: `faq_id`(1~30), `category`(상하수도 1~9 / 일반행정 10~21 / 대중교통 22~30), `question`, `answer`. `faq_keyword`: FAQ마다 키워드 한 줄씩 |
| 매칭 1 | 질문의 공백을 지운다. |
| 매칭 2 | 질문에 포함된 키워드의 글자 수 합이 가장 큰 FAQ를 고른다. |
| 매칭 3 | 점수가 0이면 매칭 없음 → `NO_ANSWER`, 상담원 연결 안내 |
| 주의 | 2020년 데이터라 지금과 다를 수 있다. 화면에 "시연용 예시 데이터"를 표시하기로 했지만 아직 표시하지 않는다. AI Hub 원본 JSON은 재배포 제한이라 레포에 두지 않는다. |
| 예정 | FAQ를 가상 통신사 "세이프모바일"의 [FAQ 20개](../faq.md)로 바꾸고, 실제 AI 답변을 붙인 뒤 키워드 매칭과 `faq_keyword`를 없앤다 |

### 저장 규칙

DB에 저장하지 않는다. 호출 결과는 서버 로그로만 남긴다. (contract.md D-12, NFR-010 Won't)

| 남길 값 | 남기지 않을 값 |
| --- | --- |
| chatId, 성공 여부, 응답 시간(ms), 실패 유형, 답변 출처(`answerSource`) | 고객 질문·AI 답변 내용 (개인정보·폭언이 섞일 수 있음, 코드 컨벤션 7.2) |

### 예외 상황

| 상황 | 처리 |
| --- | --- |
| 10초 초과 | 호출을 끊고 success=false, failureType=TIMEOUT 반환 |
| AI 오류 | success=false, failureType=ERROR 반환. 예외를 밖으로 던지지 않음 |

### 설계 이유

- 실패를 예외로 던지지 않는다. 응대는 FAQ로 대체하고 요약은 "요약 없음"을 저장하는 식으로 대응이 기능마다 다르다. 예외로 던지면 호출하는 곳마다 try-catch가 필요하고, 하나만 빠져도 상담 처리까지 같이 실패한다.
- 타임아웃과 호출 결과 로그를 게이트웨이 안에서 처리한다. 호출하는 쪽에 맡기면 기능마다 10초 규칙이 달라지고 로그가 빠진다.
- 폭언 분류는 SafeDesk 때 범위에서 뺐다. Cushion에서 아래처럼 넣는다.

### 예정: Cushion에서 바뀔 내용

아직 코드에 없다. 게이트웨이가 목업 대신 Python AI 서버(FastAPI, 포트 8000)를 HTTP로 부른다. 요청과 응답 형식은 [ai-design.md 6장](../ai-design.md#6-python-api)에 있다.

| 메서드 | Python API | 제한 시간 | 실패하면 |
| --- | --- | --- | --- |
| `moderate()` | AI-01 `/moderate` | 3초 | 금칙어 결과만 쓴다 |
| `reply()` | AI-02 `/reply` | 재시도 포함 10초 | 상담원 연결을 제안한다. FAQ로 대신하지 않는다 |
| `handoff()` | AI-03 `/handoff` | 정하지 않음 | 문의 카드의 요청 자리를 비워 둔다 |

- 실패를 예외 대신 결과값으로 돌려주는 방식은 그대로 둔다.
- 걸린 시간, 성공 여부, 사용 토큰은 Python 서버 로그에 남긴다. 고객 메시지와 답변은 남기지 않는다.
- 자동 테스트에서는 지금처럼 가짜 게이트웨이로 정상·지연·오류를 흉내 낸다.
- 최근 대화와 FAQ 전체를 넘겨야 해서 `AiReplyRequest`가 바뀌고, CUS-02 코드도 함께 고친다.
