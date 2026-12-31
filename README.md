# Cushion

**거친 말은 쿠션이 받고, 상담원에겐 요청만.** 상담원이 폭언을 읽지 않고도 상담을 끝낼 수 있게 돕는 AI 상담 서비스입니다.
팀 프로젝트 SafeDesk(AI 상담원 보호 및 자동 제재 플랫폼)를 발전시키고 있습니다. 저장소·패키지·DB 이름은 `cushion`입니다.

| 구분 | 지금 되는 것 (FAQ 버튼 말고는 SafeDesk 때와 같음) | 예정 (Cushion) |
| --- | --- | --- |
| AI 상담 | 자주 묻는 질문은 버튼으로 바로 답변. 입력한 질문은 키워드로 찾은 FAQ와 목업 AI가 답변 | 입력한 질문은 정책 문서를 근거로 실제 AI가 답변 |
| 폭언 판정 | 상담원 채팅에서 금칙어로 감지 | 금칙어 + AI가 앞뒤 대화를 보고 판정 |
| 상담원 화면 | 욕 단어만 `***`로 가림 | 메시지 전체를 가리고 고객의 요청만 표시 |
| 경고·종료·이용정지 | 경고 1회, 2회째 종료, 7/30/90일 이용정지 | 그대로 |
| 배포 | 로컬 실행 | 내 PC에서 Docker로 배포 |

예정 기능의 설계와 순서는 [docs/ai-design.md](docs/ai-design.md), 개발 문서 목록은 [docs/README.md](docs/README.md)에 있습니다.

## 기술 스택

| 영역 | 기술 |
| --- | --- |
| Backend | Java 21, Spring Boot 4.0.9, Spring Data JPA, Spring Security, JWT, WebSocket |
| Frontend | Next.js 16.4.6, React 19.3.0, JavaScript (App Router) |
| Database | MySQL 8.x |
| Build | Gradle Wrapper, npm 11.19.0 |
| Runtime | Node.js 24 (LTS) |
| AI 서버 (Java와 연결 전) | Python 3.11 이상 (3.14에서 확인), FastAPI. Nemotron 3 Ultra, GLM 5.3 Flash, Gemini 3.5 Flash-Lite를 비교해서 정함 |

## 실행 환경

| 구분 | 주소 |
| --- | --- |
| Frontend | http://localhost:3000 |
| Backend | http://localhost:8080 |
| MySQL | localhost:3306 |
| AI 서버 (Java와 연결 전) | http://localhost:8000 |

## 실행 순서

### 1. MySQL

MySQL 서버 실행 후 `backend/src/main/resources/db/schema.sql`을 실행합니다.
DB(`cushion`) 생성, 테이블, 시드 데이터(계정·FAQ·금칙어·정책 기본값·샘플 상담)가 한 번에 들어갑니다.

- Workbench: File → Open SQL Script → `schema.sql` → 실행(⚡)
- 터미널(PowerShell): `& "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" -u root -p -e "source backend/src/main/resources/db/schema.sql"`

> 다시 실행하면 테이블을 지우고 다시 만듭니다. 로컬에서 넣은 데이터는 사라집니다.

이미 DB를 만들었고 금칙어만 새 목록으로 바꾸려면 `DELETE FROM banned_word;`를 실행한 뒤 `schema.sql`에서 ``INSERT INTO `banned_word` `` 한 줄만 실행하고 서버를 다시 켭니다. 직접 넣은 금칙어도 지워지니 먼저 적어 둡니다.

#### 이전 `safedesk` DB가 있는 경우

DB 이름이 `safedesk`에서 `cushion`으로 바뀌었습니다. 위 방법으로 `cushion` DB를 새로 만듭니다. `schema.sql`은 `cushion`만 만들고 고치므로 이전 `safedesk` DB와 데이터는 그대로 남습니다. 옮기지는 않습니다.

### 2. Backend

환경변수를 설정합니다. (IntelliJ 실행 구성의 Environment variables 또는 시스템 환경변수)

| 변수 | 설명 |
| --- | --- |
| `DB_USERNAME` | MySQL 계정 |
| `DB_PASSWORD` | MySQL 비밀번호 |
| `JWT_SECRET` | JWT 서명 키. **32자 이상** (짧거나 없으면 서버가 시작되지 않음) |

```
cd backend
.\gradlew.bat bootRun      # Windows
./gradlew bootRun          # macOS / Linux
```

환경변수 대신 파일로 켤 수도 있습니다. `backend/src/main/resources/application-local.yml`을 만들고 값을 내 것으로 바꿉니다. 이 파일은 `.gitignore`에 있어 커밋되지 않습니다.

```yaml
spring:
  datasource:
    username: 여기에_계정
    password: "여기에_비밀번호"
jwt:
  secret: "여기에_32자_이상의_아무_문자열"
```

```
.\gradlew.bat bootRun --args="--spring.profiles.active=local"
```

### 3. Frontend

`frontend/.env.example`을 복사해 `frontend/.env.local`을 만듭니다.

```
cd frontend
npm ci
npm run dev
```

> `npm install`이 아니라 `npm ci`를 사용합니다. (`package-lock.json` 기준으로 동일한 버전 설치)

### 4. AI 서버 (선택)

답변 API(`/reply`)만 있고 Java와 연결되지 않았습니다. 켜지 않아도 나머지는 그대로 동작합니다. Windows PowerShell 기준입니다.

지금 `/reply`는 FAQ와 정책 문서를 모두 읽고 문서 제목을 근거로 돌려줍니다. 정책 문서만 읽고 소제목과 근거 문장을 돌려주도록 바꿀 예정입니다. ([설계](docs/ai-design.md#답변-근거-바꾸기-예정))

```
cd ai-server
python -m venv .venv
.venv\Scripts\python -m pip install -r requirements-dev.txt
copy .env.example .env                    # .env가 없을 때만
.venv\Scripts\python -m app               # 서버 실행. 상태 확인은 http://localhost:8000/health
.venv\Scripts\python -m app.check_key     # API 키 확인. 세 모델을 한 번씩 부름. 뒤에 glm처럼 적으면 하나만
.venv\Scripts\python -m pytest            # 테스트. 실제 API를 부르지 않음
```

macOS / Linux는 `.venv\Scripts\python` 대신 `.venv/bin/python`을 씁니다.

`ai-server/.env`에 넣는 값입니다. 이 파일은 커밋되지 않습니다. 같은 이름의 환경변수가 있으면 그 값을 먼저 씁니다.

| 변수 | 설명 | 기본값 |
| --- | --- | --- |
| `AI_MODEL` | 기본으로 쓸 모델. `nemotron`, `glm`, `gemini` 중 하나 | `nemotron` |
| `NVIDIA_API_KEY` | `nemotron`과 `glm`이 함께 쓰는 키. 없어도 서버는 켜짐 | 없음 |
| `GEMINI_API_KEY` | `gemini`가 쓰는 키. 없어도 서버는 켜짐 | 없음 |
| `NEMOTRON_MODEL` | Nemotron 모델 id | `nvidia/nemotron-3-ultra-550b-a55b` |
| `GLM_MODEL` | GLM 모델 id | `z-ai/glm-5.3-flash` |
| `GEMINI_MODEL` | Gemini 모델 id | `gemini-3.5-flash-lite` |
| `AI_TIMEOUT_SECONDS` | AI 호출 한 번의 제한 시간(초) | `10` |
| `WIKI_DIR` | 위키 폴더. 상대 경로는 `ai-server/` 기준 | `../wiki` |

> 위키 문서는 켤 때 한 번 읽습니다. `wiki/`를 고치면 서버를 다시 켭니다.

### 5. 확인

```
cd backend
.\gradlew.bat test         # 테스트. macOS / Linux는 ./gradlew test
cd ../frontend
npm run lint
npm run build
```

> `DB_USERNAME`이 설정되어 있으면 동시성 테스트가 로컬 `cushion` DB에 데이터를 넣고 지웁니다. 없으면 이 테스트는 건너뜁니다.

## 브랜치 규칙

- `main`: 최종 배포·발표용 / `dev`: 개발 통합
- 기능 브랜치는 최신 `dev`에서 생성: `feat/*`, `fix/*`, `docs/*`, `refactor/*`, `test/*`, `chore/*`
- 모든 변경은 PR → `dev`, 리뷰어 1명 승인 후 병합
- 커밋 메시지: `type: 작업 내용` (예: `feat: FAQ 기반 Mock 상담 응답 구현`)

자세한 규칙은 노션 「Git 규칙 / 코드 컨벤션」을 참고합니다.
