# Cushion 작업 규칙

AI 코딩 도구가 작업할 때마다 읽는 문서다. 여기에는 규칙만 두고, 자세한 내용은 링크한 문서를 본다.

Cushion은 폭언은 가리고 고객의 요청만 상담원에게 전하는 AI 상담 서비스다. 팀 프로젝트 SafeDesk를 발전시키고 있다.

- **지금 기능은 FAQ 버튼 말고는 SafeDesk 때와 같다.** 이름, DB 테이블, 예시 데이터를 Cushion으로 바꾸고, AI 상담 화면에 두 단계 FAQ 버튼(CUS-06·07)을 더했다. AI 답변은 목업이고 폭언은 금칙어로만 잡는다. Cushion에서 바뀔 내용은 [docs/ai-design.md](docs/ai-design.md)에 있다.
- 저장소, 패키지(`com.cushion`), DB(`cushion`) 이름은 모두 `cushion`이다. SafeDesk는 이전 팀 프로젝트를 가리킬 때만 쓴다. 로컬 폴더 이름은 `safedesk`일 수 있다.
- 쿠션모바일은 Cushion으로 고객 상담을 하는 가상 통신사다. Cushion은 상담 서비스 이름이고, 쿠션모바일은 실제로 없는 회사다.

## 먼저 읽을 문서

| 문서 | 언제 보나 |
| --- | --- |
| [README.md](README.md) | 기술 스택, 실행 순서, 환경변수, 브랜치·커밋 규칙 |
| [docs/README.md](docs/README.md) | 개발 문서 목록과 문서를 바꾸는 방법 |
| [docs/contract.md](docs/contract.md) | 상태값, 응답 형식, errorCode, WebSocket 메시지를 다룰 때 |
| [docs/policy.md](docs/policy.md) | 경고·종료·정지 기준, 권한을 다룰 때 |
| [docs/api/](docs/api/README.md) | API를 만들거나 고칠 때 |
| [docs/ai-design.md](docs/ai-design.md) | AI 기능을 다룰 때. 아직 코드에 없는 설계다. 9장의 질문은 정해지지 않았다 |
| [docs/faq.md](docs/faq.md) | FAQ 20개를 고칠 때. `schema.sql`의 `faq`와 같아야 한다 |
| [wiki/](docs/ai-design.md#2-ai가-읽는-문서) | AI가 읽는 판정 기준, 답변 규칙, 가상 통신사 정책 문서를 고칠 때 |
| [frontend/AGENTS.md](frontend/AGENTS.md) | `frontend/` 코드를 쓰기 전에 반드시 |

문서에 「예정」이라고 적힌 것은 아직 코드에 없다. 그 밖에 문서와 코드가 다르면 한쪽으로 짐작해서 맞추지 말고, 어긋난 곳을 알린다.

## 폴더 구조

```
backend/src/main/java/com/cushion/
  ai/          AI 게이트웨이 (지금은 목업)
  auth/        회원가입, 로그인, JWT
  chat/        AI 상담, 대기열, 실시간 채팅 (REST, WebSocket)
  common/      공통 응답, 예외, 보안 설정, 이벤트
  dashboard/   관리자 대시보드
  faq/         고객용 FAQ 목록, FAQ 키워드 매칭
  history/     상담 이력(admin, agent, customer), 상세, 요약
  member/      회원
  moderation/  폭언 필터, 경고, 자동 종료
  sanction/    위반, 이용정지, 제재 정책
backend/src/main/resources/db/schema.sql   테이블과 시드 데이터
frontend/app/  화면 (customer, agent, admin, login, signup)
docs/          개발 문서 (사람이 읽는다)
ai-server/     Python AI 서버. /reply만 있고 Java와 연결되지 않았다. eval/은 답변 평가
wiki/          AI가 읽는 문서 (abuse, answer, policy). ai-server가 켜질 때 읽는다
```

## 명령

실행 순서와 환경변수는 [README.md](README.md)의 「실행 순서」를 따른다. Windows에서는 `./gradlew` 대신 `.\gradlew.bat`을 쓴다.

| 위치 | 명령 | 하는 일 |
| --- | --- | --- |
| `backend/` | `./gradlew bootRun` | 서버 실행 (MySQL과 환경변수 필요) |
| `backend/` | `./gradlew test` | 테스트. `DB_USERNAME`이 없으면 DB 테스트는 건너뛴다 |
| `backend/` | `./gradlew build -x test` | 빌드 (CI와 같음) |
| `ai-server/` | `.venv\Scripts\python -m app` | AI 서버 실행 (포트 8000) |
| `ai-server/` | `.venv\Scripts\python -m pytest` | 테스트. 실제 AI API를 부르지 않는다 |
| `frontend/` | `npm ci` | 패키지 설치. `npm install`은 쓰지 않는다 |
| `frontend/` | `npm run dev` | 개발 서버 실행 |
| `frontend/` | `npm run lint` | ESLint 검사 (CI와 같음) |
| `frontend/` | `npm run build` | 빌드 (CI와 같음) |

- CI는 백엔드 테스트를 돌리지 않는다. 백엔드를 고치면 직접 `./gradlew test`를 돌린다.
- 프론트 테스트 명령은 없다. lint와 build로 확인한다.

## 꼭 지킬 규칙

### 데이터베이스

- 로컬에 남아 있는 `safedesk` DB는 이전 프로젝트의 것이다. 바꾸거나 지우지 않는다.
- `schema.sql`을 실행하면 테이블을 모두 지우고 다시 만든다. 사용자가 시킬 때만 실행한다.
- `DB_USERNAME`이 설정된 상태로 테스트를 돌리면 동시성 테스트가 로컬 `cushion` DB에 데이터를 넣고 지운다. 사용자가 시키지 않았으면 이 변수를 빼고 돌린다.
- `ddl-auto: validate`라서 엔티티와 테이블이 다르면 서버가 뜨지 않는다. 테이블을 바꾸면 엔티티와 `schema.sql`을 함께 고치고, 이미 DB를 만든 사람이 실행할 SQL을 README에 적는다.

### 상담원 보호

- 폭언 원문은 `abuse_log`에만 저장한다. 상담원에게 가는 REST 응답과 WebSocket 메시지에는 넣지 않는다.
- AI 상담 중 고객 메시지는 지금 가리지 않은 채 상담원에게 보인다. 이 부분을 고칠 때는 ai-design.md 3장을 따른다.
- 고객이 보낸 문장, AI 답변, 폭언 원문을 로그에 남기지 않는다.
- 권한과 이용정지는 화면에서 숨기는 것으로 끝내지 않고 서버에서 검사한다.

### 백엔드

- 응답은 `ApiResponse`로 감싸고, 오류는 `BusinessException`과 `ErrorCode`로 던진다.
- AI는 `AiGateway`를 거쳐서만 부른다. AI를 기다리는 동안 DB 트랜잭션과 행 잠금을 잡고 있지 않는다. (`BotMessageService` 참고)
- WebSocket 메시지는 DB 커밋 뒤에 보낸다. (`ChatService.sendAfterCommit` 참고)
- 상담 상태는 행 잠금이나 조건부 UPDATE로 바꾼다. 잠금은 트랜잭션의 첫 조회여야 한다.

### AI

- 금칙어로 잡은 폭언을 AI가 뒤집게 만들지 않는다. 횟수와 제재는 Java가 정한다.
- 고객 화면에 새로운 목업 답변이나 키워드 대체 답변을 넣지 않는다.
- 전화번호와 주민등록번호는 AI API로 보내기 전에 가린다.
- `wiki/`에 시험 문장을 넣지 않는다. 실제 통신사의 이름이나 문구도 쓰지 않는다.
- 정책 문서는 매번 전체를 프롬프트에 넣는다. 지금은 FAQ도 함께 넣지만 [뺄 예정](docs/ai-design.md#답변-근거-바꾸기-예정)이다. 벡터 DB나 문서 검색(RAG)을 시키지 않았으면 만들지 않는다.
- `wiki/policy/`의 금액과 기간은 여러 문서에 나온다. 하나를 바꾸면 나머지와 [docs/faq.md](docs/faq.md), [docs/policy-sources.md](docs/policy-sources.md)도 찾아 맞춘다. 문서마다 1~2쪽을 넘기지 않는다.
- 챗봇 답변을 사람이 평가할 파일은 [human-eval/human-eval.md](human-eval/human-eval.md)를 읽고 그 폴더의 틀로 만든다. 새로 디자인하지 않는다.
- 봇을 평가할 때는 [bot-eval/bot-eval.md](bot-eval/bot-eval.md)를 읽고 따른다. 규칙이나 기준을 마음대로 바꾸지 않는다.
- 약관 같은 PDF나 거기서 옮긴 원문을 저장소에 넣지 않는다.

### 문서와 Git

- 코드를 바꾸면 관련 문서도 같은 PR에서 고친다. `contract.md`의 값은 혼자 바꾸지 않는다.
- 브랜치는 최신 `dev`에서 만들고 PR도 `dev`로 보낸다. 커밋 메시지는 `type: 작업 내용` 형식이다.
- 이 저장소는 팀 저장소의 포크다. PR은 `gh pr create --repo NateYu710/cushion --base dev`처럼 대상을 적어서 연다. 원본 팀 저장소에는 올리지 않는다.
- 비밀번호, JWT 키, API 키를 코드·문서·커밋에 넣지 않는다. 환경변수로만 받는다.
