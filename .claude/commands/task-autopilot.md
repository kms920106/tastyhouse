---
description: docs/tasks 스펙(backend.md·frontend.md) 또는 검증 이슈 파일(playwright-issue-v{N}.md·api-issue-v{N}.md)을 인자로 받아 autopilot으로 구현·수정
---

`docs/tasks`의 스펙 문서 또는 검증 이슈 파일 하나를 기준으로 구현·수정을 진행해줘. 구현은 반드시 Skill 도구로 `oh-my-claudecode:autopilot` 스킬을 호출해서 진행하고, 아래에서 정한 스펙 경로를 스킬 인자에 넣어.

## 인자 해석
- `backend` → `docs/tasks/backend.md`, `frontend` → `docs/tasks/frontend.md`
- `{덩어리-slug}/backend`, `{덩어리-slug}/frontend` → `docs/tasks/{덩어리-slug}/backend.md` 등
- `playwright-issue`·`api-issue`(예: `playwright-issue-v2`, `{덩어리-slug}/api-issue-v1`) → 해당 `docs/tasks/…-issue-v{N}.md`. 번호를 생략하면 같은 위치에서 번호가 가장 큰 파일을 써.
- `docs/`로 시작하거나 `.md`로 끝나는 값은 경로로 그대로 사용해.
- 인자가 비어 있거나 해당 파일이 없으면 구현을 시작하지 말고, `docs/tasks` 아래에서 찾은 후보 경로를 보여주고 끝내. (AskUserQuestion 사용 시 선택지 체크리스트로)
- 파일명이 `*-issue-v{N}.md`면 작업 설명은 "검증 이슈 수정"이야. 이슈를 건별로 수정하고, 이슈 파일의 각 항목 **조치 상태**를 갱신하는 것(이 파일 쓰기)만 예외로 허용해. 수정 후 backend 코드가 바뀌었으면 `backend`에서 `./gradlew :{모듈}:build`까지 수행하되 **실행 중인 jar가 있으면 먼저 내리고** 재기동은 하지 마. 끝나면 "재검증은 `/task-verify-ui`(또는 `/task-verify-api`)로 별도 실행"이라고 안내해.
- 스펙이 `backend.md`면 "backend 구현", `frontend.md`면 "frontend 구현"을 스킬 인자의 작업 설명으로 함께 전달해.

## 지킬 규칙
이 저장소의 규칙은 루트 `CLAUDE.md`와 해당 모듈 `AGENTS.md`가 소유하므로 여기에 다시 적지 않아. 스킬 인자에는 아래 확인 사항만 추가로 전달해.
- 커밋은 하지 말고, 끝나면 추천 커밋 메시지를 제시해.
- 브라우저 검증·개발 서버 기동·frontend 빌드는 하지 않고, 완료 보고에 "브라우저 검증은 별도 세션 대상"이라고만 밝혀.
- `frontend.md` 구현 전에는 스펙의 API가 실제 Java 컨트롤러·응답 record와 일치하는지 대조해. 스펙은 설계안이라 어긋날 수 있어.
- 스키마 변경(`docs/tasks/**/schema.sql` 또는 `*.sql`)이 있으면 직접 실행하지 말고 사람이 적용해야 한다고 보고해.
- 응답은 한국어로 작성하고, 서브에이전트에도 한국어로 보고하라고 지시해.

## 추가 지시
$ARGUMENTS
