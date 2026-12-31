# 개발 문서

> **지금 코드의 기준은 이 폴더다.** 값이 노션과 다르면 이 폴더를 따른다.
> 앞으로 만들 Cushion 기능은 노션의 Cushion 페이지에서 설계를 정하고 [ai-design.md](ai-design.md)로 옮긴다. 여기 문서에서 「예정」이라고 적힌 것은 아직 코드에 없다.
> 2026-11-11 노션 문서를 개발에 필요한 내용만 남겨 다시 정리했다. SafeDesk 팀 프로젝트 때의 담당자와 일정은 기록으로 남겨 둔다. 이전 변환본은 git 기록(`8f6b86e`, `c0e0e3f`)에 있다.

| 문서 | 언제 보나 |
| --- | --- |
| [contract.md](contract.md) | 다른 담당자와 주고받는 값: 상태 enum, URL 규칙, 응답 형식, errorCode, 종료 처리, 내부 이벤트, WebSocket 메시지, 화면 라우트. **맨 위 「확정 필요」부터 본다** |
| [policy.md](policy.md) | 동작 규칙과 숫자: 상태 전이, 폭언 2회 종료, 정지 7/30/90일, 권한표, 오류 문구, 요구사항 ID |
| [api/](api/README.md) | API별 요청·응답·예외 상세 (46개. 이 중 7개는 아직 구현하지 않음) |
| [ai-design.md](ai-design.md) | Cushion에서 만들 AI 기능의 설계: 서버 구성, 폭언 판정, AI 답변, Python API, DB 변경, 만드는 순서. **DB 변경(7장), 버튼으로 보는 FAQ, AI 서버의 `/reply`(Java와 연결 전)만 반영했고 나머지는 아직 코드에 없다** |
| [faq.md](faq.md) | 쿠션모바일 FAQ 20개: 문의 유형, 질문, 답, 근거. `faq` 테이블의 원본이다 |
| [policy-sources.md](policy-sources.md) | `wiki/policy/`의 요금과 규칙을 정할 때 참고한 실제 자료, 실제와 같은 값과 지어낸 값 |
| [checklist.md](checklist.md) | 완료 기준: 시연 흐름과 예외 상황 체크리스트. D4 연동, D6 통합 테스트, D7 리허설에 사용. 지금 코드 기준이고, Cushion에서 바뀔 항목은 맨 아래에 있다 |

AI가 읽는 판정 기준, 답변 규칙, 가상 통신사 정책 문서는 이 폴더가 아니라 [`wiki/`](ai-design.md#2-ai가-읽는-문서)에 있다. `wiki/policy/`는 통신사 안내 문서이고, 이 폴더의 `policy.md`는 이 서비스의 동작 규칙이다.

## 문서를 바꿀 때

- 코드와 같은 PR에서 문서도 고친다. 리뷰어가 둘을 같이 본다.
- 예정 기능을 구현하면 `ai-design.md`의 내용을 해당 문서로 옮기고 「예정」 표시를 지운다.
- `contract.md`의 값, 다른 사람 API 문서는 혼자 바꾸지 않는다. 「확정 필요」에 올리고 Daily Scrum에서 정한다.
- 역할 분담·일정·진행 상태는 노션 WBS와 GitHub Issues에서 관리한다. 여기 두지 않는다.
