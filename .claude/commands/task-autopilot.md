---
description: docs/tasks 스펙을 autopilot으로 구현한다(인자 없음/all/{slug}는 backend.md → frontend.md 순차 실행, backend·frontend·이슈 파일 인자는 그 문서 하나만)
---

`docs/tasks`의 스펙 문서 또는 검증 이슈 파일을 기준으로 구현·수정을 진행해줘. 인자가 `backend.md`·`frontend.md` 묶음(아래 "묶음 실행")이면 두 문서를 순서대로, 그 밖에는 문서 하나만 처리해. 구현은 반드시 Skill 도구로 `oh-my-claudecode:autopilot` 스킬을 호출해서 진행하고, 아래에서 정한 스펙 경로를 스킬 인자에 넣어.

## 인자 해석
- **묶음 실행**: 인자 없음 · `all` · `{덩어리-slug}` → 해당 폴더(`docs/tasks/` 또는 `docs/tasks/{덩어리-slug}/`)의 `backend.md` → `frontend.md` **순서로 있는 것만** 실행해. 둘 다 없으면 아래 "파일이 없으면" 규칙을 따라.
- `backend` → `docs/tasks/backend.md`, `frontend` → `docs/tasks/frontend.md`
- `{덩어리-slug}/backend`, `{덩어리-slug}/frontend` → `docs/tasks/{덩어리-slug}/backend.md` 등
- `playwright-issue`·`api-issue`(예: `playwright-issue-v2`, `{덩어리-slug}/api-issue-v1`) → 해당 `docs/tasks/…-issue-v{N}.md`. 번호를 생략하면 같은 위치에서 번호가 가장 큰 파일을 써.
- `docs/`로 시작하거나 `.md`로 끝나는 값은 경로로 그대로 사용해.
- **파일이 없으면**(묶음 실행에서는 `backend.md`·`frontend.md`가 둘 다 없을 때, 개별 인자에서는 지정한 파일이 없을 때) 구현을 시작하지 말고, `docs/tasks` 아래에서 찾은 후보 경로를 보여주고 끝내. (AskUserQuestion 사용 시 선택지 체크리스트로)
- **개별 인자**(`backend`·`frontend`·`{덩어리-slug}/backend` 등)와 **이슈 파일 인자**는 브랜치를 만들거나 바꾸지 마. 현재 브랜치가 `main`이면 구현을 시작하지 말고 "작업 브랜치에서 실행해야 함"을 보고하고 끝내(`다음 명령 없음: main에서 실행됨, 작업 브랜치 필요`).
- 파일명이 `*-issue-v{N}.md`면 작업 설명은 "검증 이슈 수정"이야. 이슈를 건별로 수정하고, 이슈 파일의 각 항목 **조치 상태**를 갱신하는 것(이 파일 쓰기)만 예외로 허용해. 수정 후 backend 코드가 바뀌었으면 `backend`에서 `./gradlew :{모듈}:build`까지 수행하되 **실행 중인 jar가 있으면 먼저 내리고** 재기동은 하지 마. 빌드 뒤에는 리포 루트에서 `python3 backend/scripts/integration_guard.py run`도 통과시켜. 끝나면 "재검증은 `/task-verify`로 별도 실행"이라고 안내해.
- 스펙이 `backend.md`면 "backend 구현", `frontend.md`면 "frontend 구현"을 스킬 인자의 작업 설명으로 함께 전달해.

## 0단계: 브랜치 준비 (묶음 실행 — 인자 없음·`all`·`{덩어리-slug}`일 때만)
main은 보호돼 있어 직접 커밋할 수 없으므로, 추적 파일을 처음 바꾸는 이 명령이 작업 브랜치를 만든다(루트 `CLAUDE.md`의 "GIT 규칙"). 이 단계는 autopilot 호출 전에 이 세션이 직접 수행해.
1. 현재 브랜치가 `main`이고 `git status --porcelain`이 비어 있지 않으면 구현을 시작하지 말고 멈춰. 변경 파일 목록과 함께 "다른 세션의 미커밋 변경 또는 이전 작업이 남아 있음"을 보고해(`다음 명령 없음: 미커밋 변경이 남아 있어 브랜치 준비 중단`). `docs/tasks/`는 gitignore 대상이라 이 검사에 걸리지 않아.
2. 대상 폴더의 `backend.md`(없으면 `frontend.md`) 머리에서 `브랜치:` 줄을 읽어 이름으로 써. 없으면 플랜 유형과 문서 제목으로 `{type}/{slug}`를 만들고, 만든 근거를 보고해.
3. 현재 브랜치가 `main`이면:
   - `git fetch origin main`
   - 같은 이름의 로컬 브랜치나 `origin/{이름}`이 이미 있으면 `-2`, `-3`…을 붙인 이름을 쓰고 보고해.
   - `git switch -c {이름} origin/main`
4. 현재 브랜치가 `main`이 아니면 `git branch -vv`로 upstream이 `[gone]`인지 봐(이미 merge돼 원격 브랜치가 삭제된 상태).
   - gone이면 AskUserQuestion: `main에서 새 브랜치로 시작`(`git switch main` 뒤 3번 수행) / `중단`
   - gone이 아니면 AskUserQuestion: `현재 브랜치 {이름}에서 계속` / `중단`. 미커밋 변경이 있으면(중단된 작업의 재개 등) 질문에 변경 파일 목록을 함께 보여줘.
5. 보고에 사용한 브랜치 이름을 적어.

## 묶음 실행 절차
1. **backend.md 먼저.** `oh-my-claudecode:autopilot`을 호출해 구현하고 `backend`에서 `./gradlew build`까지 통과시킨 뒤, 리포 루트에서 `python3 backend/scripts/integration_guard.py run`까지 통과시켜(autopilot 스킬 인자에 이 단계를 포함해). 대상 판정·Docker 감지·스탬프 기록은 그 스크립트가 소유하고, 종료 코드는 0 통과(대상 없음 포함) · 1 통합 테스트 실패 · 2 Docker 미기동 · 3 테스트 도중 대상 파일 변경이야. 종료 1이면 autopilot 안에서 고쳐서 다시 통과시켜.
2. **backend 빌드가 실패하거나, 통합 테스트가 끝내 실패(1)하거나, 종료 2·3이면 frontend는 시작하지 말고** 실패 출력·종료 코드와 함께 보고하고 멈춰.
3. backend가 끝나면 **결과 요약(추가·변경한 엔드포인트, 컨트롤러·응답 record 경로, 스키마 변경 여부)만** 정리해 두 번째 호출의 입력으로 넘겨. 전체 작업 내역을 넘기지 마(컨텍스트 절약).
4. **frontend.md는 별도의 `autopilot` 호출**로 구현해. 한 번의 호출에 두 문서를 같이 넘기지 마. frontend 구현 전 API 대조는 방금 구현한 실제 컨트롤러·응답 record와 해.
5. 한쪽 문서만 있으면 그 문서 하나만 실행하고, 생략한 쪽과 사유를 보고에 적어.
6. 보고에 **추천 커밋 메시지를 backend용·frontend용 두 개**로 나눠 제시하고, 그 아래에 루트 `CLAUDE.md` "GIT 규칙" 형식의 **PR 절차 블록**을 둬. 스키마 변경(`*.sql`)이 있으면 "`/task-verify` 전에 사람이 DB 적용 필요"라고 적어.

## 지킬 규칙
이 저장소의 규칙은 루트 `CLAUDE.md`와 해당 모듈 `AGENTS.md`가 소유하므로 여기에 다시 적지 않아. 스킬 인자에는 아래 확인 사항만 추가로 전달해.
- 커밋·push·PR 생성·merge와 브랜치 전환은 하지 말고(브랜치는 0단계에서 이미 준비됨), 끝나면 추천 커밋 메시지와 PR 절차 블록을 제시해.
- 브라우저 검증·개발 서버 기동·frontend 빌드는 하지 않고, 완료 보고에 "브라우저 검증은 별도 세션 대상"이라고만 밝혀.
- `frontend.md` 구현 전에는 스펙의 API가 실제 Java 컨트롤러·응답 record와 일치하는지 대조해. 스펙은 설계안이라 어긋날 수 있어.
- 스키마 변경(`docs/tasks/**/schema.sql` 또는 `*.sql`)이 있으면 직접 실행하지 말고 사람이 적용해야 한다고 보고해.
- 응답은 한국어로 작성하고, 서브에이전트에도 한국어로 보고하라고 지시해.

## 다른 탭에서 실행할 명령
autopilot 호출이 모두 끝난 뒤 **이 세션의 최종 보고 맨 끝**에 `**다른 탭에서 실행할 명령**` 줄을 두고, 그 아래 코드 블록에 다음 명령을 한 줄에 하나씩 적어. 형식과 전체 대응표는 `docs/workflow/README.md`의 "세션 종료 시 다음 명령" 절이 소유해.
- 스펙 구현·빌드·통합 테스트 성공(대상 없음 포함) → 먼저 `docs/workflow/README.md`의 "리뷰 대상 판정" 절 명령을 리포 루트에서 실행해.
  - 한 줄이라도 출력되면 → `/task-review-loop`(덩어리 폴더면 기준 스펙 경로를 붙여, 예: `/task-review-loop docs/tasks/{덩어리-slug}/backend.md`). 보고에 걸린 경로를 적고 "리뷰 대상 경로 변경으로 검증 전 리뷰"라고 밝혀.
  - 출력이 없으면 → `/task-verify`(덩어리 폴더면 `/task-verify {덩어리-slug}`). 단, 대상 폴더(덩어리면 그 폴더, 아니면 `docs/tasks/`)에 `api-verify.md`와 `playwright.md`가 **둘 다 없으면** 코드 블록 대신 `다음 명령 없음: 검증 문서 없음(의도된 생략), 커밋·PR 가능` 한 줄.
  - 어느 쪽이든 스키마 변경(`*.sql`)이 있으면 블록 바로 위에 "DB 적용 후 실행"이라고 적어.
- 이슈 파일 수정·빌드·통합 테스트 성공(대상 없음 포함) → `/task-verify`(덩어리 폴더면 slug를 붙여).
- 통합 테스트 실패(종료 1) → 코드 블록 대신 `다음 명령 없음: 통합 테스트 실패` 한 줄.
- Docker 미기동(종료 2) → 코드 블록 대신 `다음 명령 없음: Docker 미기동으로 통합 테스트 미실행(Docker 기동 후 python3 backend/scripts/integration_guard.py run)` 한 줄.
- 테스트 도중 대상 파일 변경(종료 3) → 코드 블록 대신 `다음 명령 없음: 통합 테스트 도중 대상 파일 변경, run 재실행 필요` 한 줄.
  위 3줄은 스펙 모드·이슈 모드 모두에 적용해.
- backend 빌드 실패로 중단, 파일이 없어 후보만 보여주고 끝냄 → 코드 블록 대신 `다음 명령 없음: {사유}` 한 줄.

## 추가 지시
$ARGUMENTS
