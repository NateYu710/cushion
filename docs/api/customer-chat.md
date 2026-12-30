# API 명세서 — 고객 상담·AI 상담

[← API 명세서 목차](README.md)

| API ID | Method | URL | 기능명 | 분류 | 인증 | 상태 | 담당자 | 비고 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| CUS-01 | POST | `/api/chats` | 상담 시작 | 상담 | 필요 (CUSTOMER) | 작성완료 | 심소민 | 정지 고객 차단 포함 |
| CUS-02 | POST | `/api/chats/{chatId}/bot-messages` | AI 상담 메시지 전송·응답 | AI 상담 | 필요 (CUSTOMER) | 작성완료 | 심소민 | AI 실패 시 FAQ 대체 (예정: 상담원 연결 제안) |
| CUS-03 | PATCH | `/api/chats/{chatId}/handoff` | 상담원 연결 요청 | AI 상담 | 필요 (CUSTOMER) | 작성완료 | 심소민 | AI_CHAT → QUEUED |
| CUS-04 | PATCH | `/api/chats/{chatId}/cancel` | 고객 상담 종료 (AI 응대·대기 중) | 상담 | 필요 (CUSTOMER) | 작성완료 | 심소민 | 해결 여부 대답을 함께 저장. ConsultationClosedEvent 발행 |
| CUS-05 | PATCH | `/api/dev/ai-mock-mode` | AI 목업 모드 변경 | AI 상담 | 필요 (ADMIN) | 미구현 | 심소민 | should. 실제 AI를 붙이면 만들지 않음 |
| CUS-06 | GET | `/api/faqs` | FAQ 목록 조회 (고객용) | AI 상담 | 필요 (CUSTOMER) | 작성완료 | - | 두 단계 버튼에 쓴다 |
| CUS-07 | POST | `/api/chats/{chatId}/faq-messages` | 고른 FAQ를 상담에 남기기 | AI 상담 | 필요 (CUSTOMER) | 작성완료 | - | AI를 부르지 않음 |

---

## CUS-01 상담 시작

### 기본 정보

| 항목 | 내용 |
| --- | --- |
| API ID | CUS-01 |
| 기능 | 상담 시작 |
| Method | POST |
| URL | /api/chats |
| 사용 화면 | SCR-004 고객 메인 (상담 시작 버튼) |
| 인증 필요 | 예 (CUSTOMER) |
| 설명 | 고객의 새 상담을 AI_CHAT 상태로 만든다. 이용정지 고객과 진행 중 상담이 있는 고객은 서버에서 막는다. (REQ-004, REQ-022) |

### 요청

Request Body 없음. customerId는 JWT에서 꺼낸다.

### 응답

201 Created

```json
{
  "success": true,
  "data": {
    "chatId": 12,
    "status": "AI_CHAT",
    "createdAt": "2026-11-11T10:00:00"
  },
  "message": "상담이 시작되었습니다."
}
```

### 처리 순서

1. JWT에서 customerId를 꺼낸다.
2. 해제 일시가 현재보다 뒤인 제재가 있으면 403을 돌려준다.
3. 상태가 AI_CHAT·QUEUED·IN_PROGRESS인 상담이 있으면 409를 돌려준다.
4. CONSULTATION을 status=AI_CHAT으로 저장한다.

### 예외 상황

| 상황 | HTTP | errorCode | 처리 |
| --- | --- | --- | --- |
| 비로그인 | 401 | UNAUTHORIZED | 로그인 화면으로 이동 |
| 고객이 아닌 계정 | 403 | ACCESS_DENIED | 접근 거부 |
| 이용정지 중 | 403 | CUSTOMER_SANCTIONED | data에 `reason`, `releaseAt`을 담는다. 프론트는 SCR-009로 이동 |
| 진행 중 상담 있음 | 409 | CHAT_ALREADY_OPEN | data에 기존 `chatId`, `status`를 담는다. 프론트는 상태에 맞는 화면(AI_CHAT→SCR-005, QUEUED→SCR-006, IN_PROGRESS→SCR-007)으로 이동 |

정지 안내 문구 예: "상담 중 폭언으로 이용이 정지되었습니다. {releaseAt}에 해제됩니다." 기간은 고정하지 않는다(2회차면 30일).

### 설계 이유

- 정지 판단을 이 API에서 한다. 고객 메인에서 HIS-02로 미리 막아도, URL을 직접 호출하면 우회된다. (정책 5장)
- 제재 확인을 중복 상담 확인보다 먼저 한다. 정지 고객에게 "진행 중 상담이 있습니다"를 보여주면 정지 사실을 모른 채 기존 상담으로 이동한다.
- 409에 기존 chatId를 준다. chatId가 없으면 고객은 화면에서 닫을 수 없는 상담에 묶여 새 상담도 못 연다.
- 첫 인사말은 저장하지 않고 화면 고정 문구로 띄운다. 저장하면 고객이 아무 말 없이 나간 상담도 메시지 1개로 잡혀 INT-01의 요약 대상과 통계가 부풀려진다.

---

## CUS-02 AI 상담 메시지 전송·응답

### 기본 정보

| 항목 | 내용 |
| --- | --- |
| API ID | CUS-02 |
| 기능 | AI 상담 메시지 전송·응답 |
| Method | POST |
| URL | /api/chats/{chatId}/bot-messages |
| 사용 화면 | SCR-005 Mock AI 상담 |
| 인증 필요 | 예 (CUSTOMER, 본인 상담만) |
| 설명 | 고객 메시지를 저장하고 AI 게이트웨이(INT-02)로 답변을 만든다. AI가 실패하거나 10초를 넘기면 FAQ 키워드 매칭 답변으로 대신한다. 처음 매칭된 FAQ의 카테고리를 CONSULTATION에 저장해 INT-01 요약에 쓴다. (REQ-005, 006, 008 / NFR-006, 010) |

### 요청

```json
{ "content": "요금은 언제 빠져나가요?" }
```

| 필드 | 타입 | 필수 | 규칙 |
| --- | --- | --- | --- |
| content | String | O | 공백 제외 1자 이상, 500자 이하 |

### 응답

200 OK

```json
{
  "success": true,
  "data": {
    "customerMessage": {
      "messageId": 201,
      "senderType": "CUSTOMER",
      "content": "요금은 언제 빠져나가요?",
      "createdAt": "2026-11-11T10:00:05"
    },
    "botMessage": {
      "messageId": 202,
      "senderType": "AI",
      "content": "청구서, 자동납부, ...",
      "createdAt": "2026-11-11T10:00:06"
    },
    "answerSource": "AI",
    "faqId": 3,
    "handoffSuggested": false,
    "handoffReason": null
  },
  "message": "응답이 생성되었습니다."
}
```

| 필드 | 값 | 의미 |
| --- | --- | --- |
| answerSource | AI | 게이트웨이 정상 응답 |
|  | FAQ_FALLBACK | AI 실패 또는 10초 초과 → FAQ 키워드 매칭으로 대체 |
|  | NO_ANSWER | 답을 주지 않고 상담원 연결을 제안함. 예: "정확한 답변을 위해 상담원을 연결해 드릴까요?" |
| handoffReason | CUSTOMER_REQUEST | 고객이 상담원을 요청함 |
|  | NO_FAQ_MATCH | AI가 실패했고 대신할 FAQ도 없음 |
|  | REPEATED_QUESTION | 같은 FAQ가 2회 연속 매칭됨 (Could) |

### 처리 순서

1. 본인 상담인지, 상태가 AI_CHAT인지 확인한다.
2. 고객 메시지를 저장한다.
3. 이관 조건을 확인한다. 메시지에 상담원 요청이 있거나 직전과 같은 FAQ가 다시 매칭되면 답변 대신 연결을 제안한다.
4. AI 게이트웨이를 호출한다. 제한 시간은 10초다.
5. 실패하거나 시간을 넘기면 FAQ 키워드 매칭으로 대신한다. 공백을 지운 질문에 포함된 키워드 글자 수 합이 가장 큰 FAQ를 고르고, 0점이면 NO_ANSWER다.
6. FAQ가 매칭됐고 CONSULTATION의 `faq_id`가 비어 있으면 그 FAQ의 `faq_id`와 카테고리를 저장한다. (`Consultation.recordFirstFaqMatch(faqId, category)`, 처음 매칭만 남는다)
7. 봇 메시지를 저장한다. FAQ로 답했으면 `message.faq_id`를 적는다. 상담원 연결을 제안하는 문구에는 적지 않는다. AI 호출 결과(응답 시간, 성공 여부, 대체 답변 사용 여부)를 서버 로그로 남긴다. (DB 저장 안 함, contract.md D-12)

### 예외 상황

| 상황 | HTTP | errorCode | 처리 |
| --- | --- | --- | --- |
| 빈 메시지, 500자 초과 | 400 | INVALID_INPUT | 입력 요청 |
| 다른 고객의 상담 | 403 | CHAT_ACCESS_DENIED | 접근 거부 |
| 없는 상담 | 404 | CHAT_NOT_FOUND | 고객 메인으로 이동 |
| QUEUED·IN_PROGRESS 상태 | 409 | CHAT_NOT_IN_BOT | 대기 중에는 AI가 답하지 않는다. 상태에 맞는 화면으로 이동 |
| CLOSED·TERMINATED 상태 | 409 | CHAT_CLOSED | 종료 결과 화면으로 이동 |
| AI 실패·10초 초과 | 200 | - | 에러로 보내지 않는다. answerSource=FAQ_FALLBACK 또는 NO_ANSWER |
| AI 응답을 기다리는 중 상담원 연결·종료 | 409 | CHAT_NOT_IN_BOT 또는 CHAT_CLOSED | 봇 답변은 저장하지 않는다. 고객 메시지는 이미 저장됐다. 상태에 맞는 화면으로 이동 |

프론트 요청 타임아웃은 15초로 둔다.

### 설계 이유

- AI 실패를 500이 아니라 200 + 대체 답변으로 준다. NFR-006과 정책 8장이 "AI 실패는 실패로 다루지 않는다"로 정했다. 500을 주면 프론트가 오류를 띄워 상담이 끊긴 것처럼 보인다.
- 고객 메시지를 AI 호출 전에 저장한다. AI가 10초를 다 쓰고 실패해도 고객이 보낸 문장은 남아야 한다.
- 이관 조건을 AI 호출보다 먼저 본다. 상담원을 원하는 고객에게 AI 답변을 한 번 더 보이면 불만이 쌓여 상담원에게 폭언으로 넘어간다. (AI Agent 회의록)
- 답에 적은 `message.faq_id`로 챗봇 답과 안내 문구를 구분한다. 대시보드의 챗봇 해결률(HIS-07)이 이 값을 쓴다.
- 카테고리는 처음 매칭된 FAQ로만 저장하고 덮어쓰지 않는다. 매번 덮어쓰면 마지막 질문이 상담 주제가 된다. INT-01은 다시 매칭하지 않고 여기서 저장한 `faq_id`를 쓴다.
- 스트리밍(SSE) 대신 완성된 답변을 주고 화면에서 한 글자씩 보인다. 목업 답변은 이미 완성된 문장이다. SSE는 기본 EventSource에 JWT 헤더를 실을 수 없어 별도 처리가 필요하다.
- 프론트 타임아웃을 15초로 둔다. 서버가 10초에 AI를 끊고 대체 답변을 만들 시간이 필요하다.
- 반복 판정은 "같은 FAQ 2회 연속"으로 한다. 문장을 그대로 비교하면 표현만 바꾼 같은 질문을 놓친다. 직접 입력한 질문끼리만 비교하고, 버튼으로 고른 질문(CUS-07)은 건너뛴다.
- 봇 답변을 저장할 때 상담 행을 잠그고 상태를 다시 본다. AI를 기다리는 동안 고객이 상담원 연결이나 종료를 누를 수 있다. 다시 보지 않으면 대기 중인 상담에 AI 답변이 끼어들고, 첫 FAQ 기록이 바뀐 상태를 AI_CHAT으로 되돌려 대기열에서 빠진다.
- 봇 메시지의 senderType은 `AI`다. message 테이블 CHECK 제약(`ck_message_sender_type`: CUSTOMER·AGENT·AI·SYSTEM)과 HIS-06이 `AI`를 쓴다. (contract.md D-05)
- 상담원 연결을 제안할 때(CUSTOMER_REQUEST, REPEATED_QUESTION)는 답을 주지 않으므로 answerSource를 NO_ANSWER로 둔다.
- 목업 AI는 NORMAL 모드에서 매칭된 FAQ 답변을 돌려준다. 맞는 FAQ가 없으면 목업 문장을 돌려준다. 시연에서 질문을 되풀이하는 문장 대신 실제 안내가 보이게 하려는 것이다.
- 고객 메시지는 폭언을 확인하지 않고 그대로 저장한다. 상담원이 이전 대화를 볼 때(API-007, HIS-06) 폭언도 그대로 보인다.

### 예정: Cushion에서 바뀔 내용

아직 코드에 없다. 설계는 [ai-design.md 4장](../ai-design.md#4-ai-상담-답변)에 있다.

| 항목 | 바뀔 내용 |
| --- | --- |
| 폭언 확인 | 고객 메시지를 금칙어와 AI(`/moderate`)로 판정한다. 폭언이면 가린 내용을 저장하고 원문은 `abuse_log`에 남긴다. 경고 횟수에는 넣지 않는다 |
| 답변 | FAQ 20개와 정책 문서 6개 전체를 근거로 AI(`/reply`)가 답한다. 키워드 매칭은 쓰지 않는다 |
| 본인 정보가 필요한 질문 | 지어내지 않고 확인 방법을 알려준 뒤 상담원 연결을 제안한다 |
| 실패 | 한 번 더 시도한다(합계 10초). 그래도 안 되면 `200`으로 상담원 연결을 제안한다. FAQ 대체 답변과 목업 답변은 없앤다 |
| 응답 필드 | `sourceDoc`(참고한 정책 문서)과 `abuseNotice`("욕설이나 비방은 상담원에게 가려져서 전달돼요.")를 더하고 `answerSource`를 뺀다 |
| handoffReason | `NO_FAQ_MATCH` 대신 `NO_EVIDENCE`를 쓰고 `AI_FAILED`를 더한다 |
| 반복 판정 | 키워드 매칭 대신 AI가 답변에 쓴 `message.faq_id`로 비교한다 |

---

## CUS-03 상담원 연결 요청

### 기본 정보

| 항목 | 내용 |
| --- | --- |
| API ID | CUS-03 |
| 기능 | 상담원 연결 요청 |
| Method | PATCH |
| URL | /api/chats/{chatId}/handoff |
| 사용 화면 | SCR-005 Mock AI 상담 → SCR-006 연결 대기 |
| 인증 필요 | 예 (CUSTOMER, 본인 상담만) |
| 설명 | 상담을 AI_CHAT에서 QUEUED로 바꾸고 `queued_at`을 기록한다. 상담원 대기열(API-001)에 요청 시각 순으로 나타난다. `queued_at`은 INT-01의 처리 요약("상담원 연결 요청")에도 쓰인다. (REQ-007) |

### 요청

Request Body 없음.

### 응답

200 OK

```json
{
  "success": true,
  "data": {
    "chatId": 12,
    "status": "QUEUED",
    "queuedAt": "2026-11-11T10:03:00"
  },
  "message": "상담원 연결을 요청했습니다."
}
```

### 처리 순서

| 현재 상태 | 처리 |
| --- | --- |
| AI_CHAT | QUEUED로 바꾸고 `queued_at` 기록 → 200 |
| QUEUED | 바꾸지 않고 기존 `queued_at` 그대로 → 200 |
| IN_PROGRESS | 409 |
| CLOSED·TERMINATED | 409 |

### 예외 상황

| 상황 | HTTP | errorCode | 처리 |
| --- | --- | --- | --- |
| 다른 고객의 상담 | 403 | CHAT_ACCESS_DENIED | 접근 거부 |
| 없는 상담 | 404 | CHAT_NOT_FOUND | 고객 메인으로 이동 |
| 이미 상담원과 연결됨 | 409 | CHAT_ALREADY_ACTIVE | SCR-007로 이동 |
| 종료된 상담 | 409 | CHAT_CLOSED | 종료 결과 화면으로 이동 |
| 요청 실패(네트워크) | - | - | 현재 화면에서 재시도 버튼 표시 |

### 설계 이유

- PATCH를 쓴다. 새 데이터가 아니라 기존 상담의 상태를 바꾼다. 정혜영 님의 수락(API-002)·종료(API-006)도 PATCH다.
- 이미 QUEUED면 에러 대신 200을 준다. 버튼 연타나 재시도로 두 번 오는 요청은 정상이다. 그리고 `queued_at`을 덮어쓰지 않아야 대기 순서가 뒤로 밀리지 않는다.
- 경로 이름을 `queue`가 아니라 `handoff`로 했다. 대기열 목록 `GET /api/chats/queue`와 겹치지 않게 하기 위해서다.

**예정:** 대기열에 등록한 뒤 AI(`/handoff`)로 고객의 요청을 정리해 `inquiry_summary`에 저장한다. 이 응답은 정리를 기다리지 않는다. 실패하면 비워 둔다. (REQ-038)

---

## CUS-04 고객 상담 종료 (AI 응대·대기 중)

### 기본 정보

| 항목 | 내용 |
| --- | --- |
| API ID | CUS-04 |
| 기능 | 고객 상담 종료 (AI 응대·대기 중) |
| Method | PATCH |
| URL | /api/chats/{chatId}/cancel |
| 사용 화면 | SCR-005 Mock AI 상담 (상담 종료 버튼), SCR-006 연결 대기 (대기 취소 버튼) |
| 인증 필요 | 예 (CUSTOMER, 본인 상담만) |
| 설명 | 상담원 연결 전 상담(AI_CHAT·QUEUED)을 고객이 끝낸다. 종료 사유와, AI 상담이면 해결됐는지에 대한 고객의 대답을 기록하고 같은 트랜잭션에서 ConsultationClosedEvent를 발행한다. 상담원 연결 후(IN_PROGRESS) 종료는 API-006이 맡는다. (REQ-013, INT-01 연계) |

### 요청

Request Body는 선택이다. 대기 취소는 보내지 않는다.

```json
{ "resolved": true }
```

| 필드 | 타입 | 필수 | 규칙 |
| --- | --- | --- | --- |
| resolved | Boolean | X | AI 상담 화면의 "궁금한 점이 해결됐나요?"에 대한 대답. 「해결됐어요」는 true, 「아직이에요」는 false |

### 응답

200 OK

```json
{
  "success": true,
  "data": {
    "chatId": 12,
    "status": "CLOSED",
    "closeReason": "QUEUE_CANCEL",
    "closedAt": "2026-11-11T10:05:00"
  },
  "message": "상담이 종료되었습니다."
}
```

### 처리 순서

1. 상담 행을 잠그고 본인 상담인지 확인한다.
2. 아래 표대로 끝낸다. 상태, 종료 사유, 대답을 한 번의 UPDATE로 저장한다.
3. 같은 트랜잭션에서 이벤트를 발행한다. 요약(INT-01)은 커밋한 뒤에 만든다.

| 현재 상태 | resolved | status | close_reason | result | 이벤트 |
| --- | --- | --- | --- | --- | --- |
| AI_CHAT | true | CLOSED | NORMAL | RESOLVED | 발행 |
| AI_CHAT | false | CLOSED | NORMAL | UNRESOLVED | 발행 |
| AI_CHAT | 없음 | CLOSED | NORMAL | 비워 둠. 요약이 UNRESOLVED로 채운다 | 발행 |
| QUEUED | 없음 | CLOSED | QUEUE_CANCEL | 비워 둠. 요약이 UNRESOLVED로 채운다 | 발행 |
| QUEUED | 있음 | 바꾸지 않음 | - | - | 409 |
| CLOSED·TERMINATED | 상관없음 | 바꾸지 않음 | - | 먼저 저장한 값 그대로 | 발행 안 함, 현재 상태로 200 |
| IN_PROGRESS | 상관없음 | 바꾸지 않음 | - | - | 409 |

closed_by는 모두 CUSTOMER다.

### 예외 상황

| 상황 | HTTP | errorCode | 처리 |
| --- | --- | --- | --- |
| 다른 고객의 상담 | 403 | CHAT_ACCESS_DENIED | 접근 거부 |
| 없는 상담 | 404 | CHAT_NOT_FOUND | 고객 메인으로 이동 |
| resolved가 true, false가 아님 | 400 | INVALID_INPUT | 종료하지 않음 |
| 대답을 보냈는데 이미 QUEUED (다른 탭에서 상담원 연결) | 409 | CHAT_NOT_IN_BOT | 연결 대기 화면으로 이동 |
| 취소 직전에 상담원이 수락함 | 409 | CHAT_ALREADY_ACTIVE | "상담원이 연결되었습니다" 안내 후 SCR-007로 이동 |
| 이미 종료됨 | 200 | - | 이벤트는 다시 보내지 않고 종료 결과 화면으로 이동 |

### 설계 이유

- 별도 API로 둔다. INT-01이 종료 처리 담당을 심소민·정혜영·한수민으로 나눴고, QUEUE_CANCEL은 대기 화면(SCR-006)에서만 생긴다. API-006에 넣으면 상담원 권한 검사와 고객 대기 취소 규칙이 한 메서드에 섞인다.
- 상담 행을 잠근 뒤 상태 조건을 걸고 수정한다. 대기 취소와 상담원 수락(API-002)이 동시에 오면, 잠그지 않고 확인 후 저장하는 방식은 두 요청 모두 통과시킬 수 있다. 그러면 상담원은 이미 종료된 상담에 들어간다. 잠금과 조건부 수정은 먼저 커밋된 하나만 성공시킨다. 종료 사유와 대답이 옛 상태로 정해지는 일도 막는다. 수락 쪽 "먼저 처리된 1명만 성공" 규칙과 같다.
- 이벤트를 상태 변경 트랜잭션 안에서 발행한다. INT-01이 AFTER_COMMIT으로 받으므로 종료가 롤백되면 요약도 실행되지 않는다.
- 이미 종료된 상담에 다시 요청하면 200을 주고 이벤트는 다시 보내지 않는다. 연타로 에러를 보여줄 이유가 없고, 요약이 두 번 돌 이유도 없다.
- 해결 여부는 고객에게 묻는다. FAQ 답을 봤다는 것만으로는 해결됐는지 알 수 없다. 대답이 없으면 해결로 보지 않는다.
- 대답을 요약이 아니라 종료와 함께 저장한다. 요약은 커밋한 뒤에 따로 만들어서 실패할 수 있다.
- 대답은 AI 상담에 대한 것이다. 상담원 연결이 먼저 됐으면 409를 줘서 고객이 요청한 연결을 끊지 않는다.
- 묻는 창을 닫거나 화면을 나가면 아무것도 보내지 않는다. 상담은 AI_CHAT으로 남고 다시 오면 이어진다.
- 경로를 `close`가 아니라 `cancel`로 했다. `/close`는 API-006이 쓰고 있다.

---

## CUS-05 AI 목업 모드 변경

> 구현하지 않았다. 목업 모드는 `application.yml`의 `ai.mock.mode`로만 바꾼다. Cushion에서는 목업을 자동 테스트에서만 쓰므로 이 API는 만들지 않는다. 아래는 SafeDesk 때의 명세 기록이다.

### 기본 정보

| 항목 | 내용 |
| --- | --- |
| API ID | CUS-05 |
| 기능 | AI 목업 모드 변경 (should, 시연용) |
| Method | PATCH |
| URL | /api/dev/ai-mock-mode |
| 사용 화면 | 없음 (시연 중 Postman 또는 관리자 화면에서 호출) |
| 인증 필요 | 예 (ADMIN) |
| 설명 | AI 목업의 동작을 정상·지연·오류 중 하나로 바꾼다. 서버를 재시작하지 않고 시나리오 3(AI 실패 시 FAQ 대체)을 시연하기 위한 API다. (REQ-006 검증) |

### 요청

```json
{ "mode": "DELAY" }
```

| mode | 동작 |
| --- | --- |
| NORMAL | FAQ 기반 답변을 0.5~1초 뒤 반환 |
| DELAY | 12초 대기 → 게이트웨이 10초 타임아웃 → FAQ 대체 |
| ERROR | 즉시 실패 → FAQ 대체 |

### 응답

200 OK

```json
{ "success": true, "data": { "mode": "DELAY" }, "message": "AI 목업 모드가 변경되었습니다." }
```

### 예외 상황

| 상황 | HTTP | errorCode | 처리 |
| --- | --- | --- | --- |
| 3개 외의 값 | 400 | INVALID_INPUT | 저장하지 않음 |
| ADMIN이 아님 | 403 | FORBIDDEN_ROLE | 접근 거부 |
| 서버 재시작 | - | - | `application.yml`의 `ai.mock.mode` 값으로 돌아간다 |

### 설계 이유

- 설정 파일만 쓰면 시연 중에 서버를 재시작해야 한다. 그러면 WebSocket 연결이 모두 끊겨 진행 중이던 다른 시연 흐름이 깨진다.
- 모드는 서버 전체에 적용되므로 ADMIN만 바꾼다.

---

## CUS-06 FAQ 목록 조회 (고객용)

### 기본 정보

| 항목 | 내용 |
| --- | --- |
| API ID | CUS-06 |
| 기능 | FAQ 목록 조회 (고객용) |
| Method | GET |
| URL | /api/faqs |
| 사용 화면 | SCR-005 AI 상담 (문의 유형 → 질문 버튼) |
| 인증 필요 | 예 (CUSTOMER) |
| 설명 | FAQ 전체를 `faq_id` 순서로 준다. 이 순서가 문의 유형 순서다. 페이지를 나누지 않는다. (REQ-005) |

### 응답

200 OK

```json
{
  "success": true,
  "data": [
    { "faqId": 1, "category": "요금제", "question": "요금제는 어떤 것이 있어요?" },
    { "faqId": 5, "category": "청구·환불", "question": "요금은 언제 빠져나가요?" }
  ],
  "message": "요청이 처리되었습니다."
}
```

### 예외 상황

| 상황 | HTTP | errorCode | 처리 |
| --- | --- | --- | --- |
| 로그인하지 않음 | 401 | UNAUTHORIZED | 로그인 화면으로 이동 |
| 고객이 아님 | 403 | ACCESS_DENIED | 접근 거부 |

목록을 받지 못하면 화면은 버튼 대신 안내 문구를 보여준다. 직접 입력은 그대로 쓸 수 있다.

### 설계 이유

- 문의 유형으로 묶는 일은 화면이 한다. 유형을 누르는 것은 서버에 보내지 않고 저장하지 않는다.
- 답은 주지 않는다. 질문을 고르면 CUS-07이 답을 저장하면서 함께 준다. 그래야 화면에 보인 답과 기록이 같다.

---

## CUS-07 고른 FAQ를 상담에 남기기

### 기본 정보

| 항목 | 내용 |
| --- | --- |
| API ID | CUS-07 |
| 기능 | 고른 FAQ를 상담에 남기기 |
| Method | POST |
| URL | /api/chats/{chatId}/faq-messages |
| 사용 화면 | SCR-005 AI 상담 (질문 버튼) |
| 인증 필요 | 예 (CUSTOMER, 본인 상담만) |
| 설명 | 고객이 고른 FAQ의 질문과 답을 메시지 두 줄로 저장하고 답을 돌려준다. AI와 키워드 매칭을 부르지 않는다. (REQ-005) |

### 요청

```json
{ "faqId": 5 }
```

| 필드 | 타입 | 필수 | 규칙 |
| --- | --- | --- | --- |
| faqId | Long | O | CUS-06에서 받은 값. 질문과 답은 받지 않는다 |

### 응답

200 OK. 메시지 모양은 CUS-02와 같다.

```json
{
  "success": true,
  "data": {
    "customerMessage": {
      "messageId": 201,
      "senderType": "CUSTOMER",
      "content": "요금은 언제 빠져나가요?",
      "createdAt": "2026-11-11T10:00:05"
    },
    "botMessage": {
      "messageId": 202,
      "senderType": "AI",
      "content": "한 달 동안 쓴 요금이 다음 달 25일에 빠져나가요. ...",
      "createdAt": "2026-11-11T10:00:05"
    },
    "faqId": 5
  },
  "message": "FAQ 답변을 불러왔습니다."
}
```

### 처리 순서

한 트랜잭션에서 처리한다. 실패하면 아무것도 저장하지 않는다.

1. 상담 행을 잠그고 본인 상담인지, 상태가 AI_CHAT인지 확인한다.
2. `faqId`로 질문과 답을 DB에서 읽는다.
3. 질문은 `CUSTOMER`, 답은 `AI` 메시지로 저장한다. 두 줄 모두 `message.faq_id`를 적는다.
4. CONSULTATION의 `faq_id`가 비어 있으면 이 FAQ의 `faq_id`와 카테고리를 저장한다. (CUS-02 6단계와 같음)

### 예외 상황

| 상황 | HTTP | errorCode | 처리 |
| --- | --- | --- | --- |
| faqId가 없음 | 400 | INVALID_INPUT | 오류 문구 표시 |
| 없는 FAQ | 404 | FAQ_NOT_FOUND | 오류 문구 표시 |
| 다른 고객의 상담 | 403 | CHAT_ACCESS_DENIED | 접근 거부 |
| 없는 상담 | 404 | CHAT_NOT_FOUND | 고객 메인으로 이동 |
| QUEUED·IN_PROGRESS 상태 | 409 | CHAT_NOT_IN_BOT | 상태에 맞는 화면으로 이동 |
| CLOSED·TERMINATED 상태 | 409 | CHAT_CLOSED | 종료 결과 화면으로 이동 |

### 설계 이유

- 이용정지는 CUS-02처럼 따로 확인하지 않는다. 정지되면 그 상담은 이미 TERMINATED라 CHAT_CLOSED가 되고, 새 상담은 CUS-01이 막는다.
- 연속 클릭은 화면이 답을 받을 때까지 버튼을 잠가 막는다. 요청이 동시에 와도 상담 행 잠금으로 한 건씩 처리되어 질문과 답이 섞이지 않는다. 같은 FAQ를 다시 보는 것은 막지 않고 본 만큼 남긴다.
- 폭언은 확인하지 않는다. 고객이 쓴 글이 아니다.
- 질문에도 `faq_id`를 적어 직접 입력한 질문과 구분한다. 직접 입력한 질문에는 `faq_id`가 없다.
- 반복 질문 판정(CUS-02)에 넣지 않는다. 버튼으로 본 뒤 같은 내용을 입력해도 AI가 답한다.
- FAQ를 본 것만으로 해결로 보지 않는다. 해결 여부는 상담을 끝낼 때 고객의 대답(CUS-04)으로 정한다.
