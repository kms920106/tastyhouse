# AI 작업 명령어 가이드

이 저장소에서 AI(Claude Code)에게 일을 시킬 때 **채팅창에 붙여넣는 표준 명령문**을 모아둔 문서입니다. 팀 공유용이며, 명령문을 바꿀 때는 이 파일을 고칩니다.

> **동작 규칙 자체는 여기 없습니다.** AI가 각 단계에서 무엇을 어떻게 해야 하는지는 루트 `CLAUDE.md`와 각 모듈·앱의 `AGENTS.md`에 있습니다. 이 문서는 "그걸 어떻게 시작시키는가"만 다룹니다.

---

## 전체 흐름

요구사항 문서 한 벌에서 배포 가능한 코드까지, 다섯 단계로 진행합니다.

```
1. 플랜 작성       /omc-plan      → docs/tasks/{backend,frontend,playwright}.md 생성
        ↓
2. backend 구현    /task-autopilot → docs/tasks/backend.md 기준으로 구현  ┐ 인자 없이 /task-autopilot 한 번이면
        ↓
3. frontend 구현   /task-autopilot → docs/tasks/frontend.md 기준으로 구현  ┘ 2 → 3을 순서대로 실행
        ↓
4. 검증            /task-verify → docs/tasks/api-verify.md(jar 기동 + curl) → playwright.md(MCP Playwright) 순서로 한 세션에서 실행
                                   이슈 있으면 api-issue-v{N}.md / playwright-issue-v{N}.md 작성 후 종료
        ↓
4'. 이슈 수정      /task-autopilot docs/tasks/*-issue-v{N}.md (다른 탭) → 수정 후 4 재실행
        ↓
5. 리뷰 + 수정      /task-review   → 커밋 대기 변경을 스펙과 대조해 리뷰
                   /task-fix-review → 지적을 판정해 필요한 것만 수정, docs/tasks/review-decisions.md에 기록
```

**단계마다 세션을 새로 여는 것을 권장합니다.** 플랜·구현·검증은 요구되는 컨텍스트가 다르고, 한 세션에 몰아넣으면 앞 단계의 판단이 뒤 단계를 편향시킵니다. 특히 4단계 검증은 MCP Playwright가 필요해 세션 조건 자체가 다릅니다.

**2·3단계 순서는 지킵니다.** frontend가 호출할 API가 없으면 구현 검증이 불가능하므로 backend가 먼저입니다. `/task-autopilot`을 인자 없이 실행하면 이 순서로 두 단계를 이어서 수행합니다(2단계 참조).


**각 세션은 끝날 때 다음 명령을 알려 줍니다.** 아래 "세션 종료 시 다음 명령" 절을 참조합니다.

---

## 세션 종료 시 다음 명령

plan 계열 명령과 `/task-*` 명령으로 시작한 세션은 응답 **맨 끝**에 다음 단계 명령을 아래 형식으로 적습니다. 이 블록을 복사해 다른 탭에 붙여넣으면 다음 단계가 시작됩니다.

````markdown
**다른 탭에서 실행할 명령**

```
/task-verify
```
````

- 명령이 여러 개면 코드 블록 안에 한 줄에 하나씩 적습니다. 덩어리 폴더 작업이면 slug나 경로를 붙입니다.
- 다음 명령이 없으면(질문 대기·실패로 중단·지적 없음 등) 코드 블록 대신 `다음 명령 없음: {사유}` 한 줄을 적습니다.

| 세션 | 결과 | 다음 명령 |
|---|---|---|
| plan 계열 | `docs/tasks` 문서 작성 완료 | `/task-autopilot` (덩어리면 `/task-autopilot {slug}`) |
| `/task-autopilot` (스펙) | 구현·빌드 성공 | `/task-verify` (덩어리면 `/task-verify {slug}`). `*.sql`이 있으면 블록 위에 "DB 적용 후 실행" |
| `/task-autopilot` (스펙) | backend 빌드 실패로 중단 | `다음 명령 없음: 빌드 실패` |
| `/task-autopilot` (이슈 파일) | 수정 완료 | `/task-verify` |
| `/task-verify` | 이슈 있음 | 이슈 파일마다 `/task-autopilot docs/tasks/…-issue-v{N}.md` |
| `/task-verify` | 이슈 없음 | `/task-review` (덩어리면 기준 스펙 경로를 붙임) |
| `/task-review` | 지적 1건 이상 | `/task-fix-review` |
| `/task-review` | 지적 없음 | `다음 명령 없음: 지적 없음, 커밋 가능` |
| `/task-fix-review` | 수정 1건 이상 | `/task-review`. backend 코드가 바뀌었으면 `/task-verify`도 함께 |
| `/task-fix-review` | 전부 "수정 안 함" | `다음 명령 없음: 수정 없음, 커밋 가능` |
| `/task-review-loop` | HIGH·MEDIUM 0으로 종료 | `/task-verify` (루프 중 코드가 바뀌었으므로 다시 검증) |
| `/task-review-loop` | 반복 지적·라운드 한도·수정 없음으로 중단 | `/task-fix-review` |

각 명령 파일(`.claude/commands/task-*.md`)의 "다른 탭에서 실행할 명령" 절에는 이 표에서 자기 행만 옮겨 둡니다. 행을 바꾸면 그 명령 파일도 함께 고칩니다.

**Stop 훅이 이 형식을 강제합니다.** `.claude/hooks/next-command-guard.py`(`.claude/settings.json`의 `Stop`에 등록)는 transcript에서 메인 스레드의 마지막 슬래시 명령을 찾습니다. 그 명령이 `/task-*`·`/plan`·`/oh-my-claudecode:{plan,omc-plan,ralplan}`이고 마지막 응답에 블록도 `다음 명령 없음:` 줄도 없으면, 종료를 한 번 막고 덧붙이게 합니다. 그 밖의 명령이나 일반 대화 세션은 검사하지 않습니다. 새 `/task-*` 명령 파일을 추가하면 자동으로 검사 대상이 되므로 그 파일에도 이 절을 둡니다([결정 0081](#decision-0081)).

---

## 1. 플랜 작성

요구사항 문서(PDF·이미지·명세 등)를 분석해 구현 스펙 문서를 만듭니다.

```
/oh-my-claudecode:omc-plan
docs/tasks/request.pdf 문서를 분석하고 플랜 작성
```

**산출물** — `docs/tasks/` 아래에 고정된 파일명으로 생성됩니다.

| 파일 | 내용 |
|---|---|
| `backend.md` | 엔드포인트·요청·응답·인증·에러코드·스키마 변경 |
| `frontend.md` | 대상 앱·라우트·컴포넌트·폼 스키마·API 대응 |
| `playwright.md` | e2e 검증 시나리오 (검증 대상 화면 / 정상 플로우 / 예외 케이스) |
| `api-verify.md` | backend API 실호출 검증 시나리오 (사전 조건 / 요청 → 기대 응답 / 에러 케이스). backend API 변경이 있을 때만 |
| `*.sql` | DB 스키마 변경이 있을 때 (직접 실행하지 않고 사람에게 적용 요청) |

해당 영역 변경이 없으면 그 문서는 만들지 않고, 무엇을 왜 생략했는지 보고에 나옵니다.

**플랜 세션은 이 문서들을 쓰고 끝납니다.** 승인 창에서 플랜을 승인해도 그 세션은 코드를 고치지 않습니다. 구현은 **다른 탭에 새 세션을 열어** 아래 2단계의 `/task-autopilot` 명령으로 시작합니다(규칙: 루트 `CLAUDE.md`의 "플랜 세션은 `docs/tasks` 문서 작성에서 끝납니다" 절).

### 작업이 여러 기능으로 나뉘면 하위 폴더로 갈립니다

플랜 세션이 판단하기에 **독립적으로 구현·검증할 수 있는 기능이 여럿**이면, 덩어리마다 하위 폴더를 만들어 각각 문서 한 벌을 작성합니다.

```
docs/tasks/
  README.md                 ← 덩어리 목록·진행 순서·의존 관계 (먼저 읽으세요)
  {덩어리-slug}/
    backend.md  frontend.md  playwright.md  schema.sql
```

이때 **2~5단계 명령에 폴더 경로를 함께 넣고, 덩어리 하나씩 순서대로 진행합니다.**

```
/oh-my-claudecode:autopilot
docs/tasks/{덩어리-slug}/backend.md backend 구현
```

```
/oh-my-claudecode:autopilot
docs/tasks/{덩어리-slug}/frontend.md frontend 구현
```

```
docs/tasks/{덩어리-slug}/playwright.md 검증해줘.
이슈 있으면 자동 루프로 수정까지 진행해줘.
```

**진행 순서는 `docs/tasks/README.md`가 정합니다.** 뒤 덩어리가 앞 덩어리의 화면 위에 얹히거나, 주문 경로처럼 파급이 큰 변경이 뒤에 배치돼 있어 임의 순서로 착수하면 막힙니다.

검증에서 이슈가 나오면 이슈 파일도 그 덩어리 폴더 안에 만듭니다(`docs/tasks/{덩어리-slug}/playwright-issue-v1.md`).

> **파일명이 고정이라 새 플랜을 쓰면 기존 문서를 덮어씁니다.** `docs/tasks/*`는 `.gitignore` 대상이라 git 히스토리에도 없으니, 이전 작업 문서가 필요하면 미리 백업합니다.

---

## 2. backend 구현

**기본은 한 번에 실행합니다.** 인자 없이(또는 `all`, `{덩어리-slug}`) 실행하면 `backend.md` → `frontend.md` 순서로, 있는 문서만 이어서 구현합니다.

```
/task-autopilot
```

- backend 빌드(`./gradlew build`)가 실패하면 frontend는 시작하지 않고 멈춥니다.
- 두 문서는 **별도의 autopilot 호출**로 처리하고, 사이에는 backend 결과 요약(엔드포인트·컨트롤러 경로·스키마 변경)만 넘깁니다. 컨텍스트가 커지는 것을 막기 위해서입니다.
- 추천 커밋 메시지는 backend용·frontend용 두 개로 나옵니다.

한쪽만 구현하려면 인자를 줍니다.

```
/task-autopilot backend
```

덩어리 폴더 작업이면 `/task-autopilot {덩어리-slug}/backend`, 경로를 직접 줘도 됩니다(`/task-autopilot docs/tasks/backend.md`). 이 명령은 `.claude/commands/task-autopilot.md`에 있으며, 인자를 `docs/tasks/…` 경로로 바꿔 `/oh-my-claudecode:autopilot`에 넘기고 커밋 금지·브라우저 검증 제외 같은 공통 규칙을 함께 전달합니다. 규칙 본문은 `CLAUDE.md`가 소유합니다.

**스키마 변경이 있으면 이 단계 전에 SQL을 먼저 적용합니다.** 이 저장소에는 마이그레이션 도구가 없고 `ddl-auto: validate`라, 미적용 상태면 backend가 부팅 자체를 거부합니다.

```
Schema-validation: missing table [CEO_LOGIN_HISTORY]
→ APPLICATION FAILED TO START
```

DDL은 AI가 실행하지 않고 `docs/tasks/*.sql`로 작성만 하므로, **사람이 직접 DB에 적용**합니다. 접속 정보는 `backend/.env`에 있습니다.

---

## 3. frontend 구현

위 2단계의 묶음 실행이 이 단계까지 포함합니다. frontend만 따로 구현하려면 다음 명령을 씁니다.

```
/task-autopilot frontend
```

하위 폴더 작업이면 `/task-autopilot {덩어리-slug}/frontend`입니다. 구현 전에 스펙의 API를 실제 Java 컨트롤러와 대조하도록 명령에 포함되어 있습니다.

**구현 세션은 브라우저를 열지 않습니다.** 화면을 만들어도 개발 서버를 띄우거나 Playwright로 조작하지 않고, `npm run build`도 돌리지 않습니다. 화면 동작 확인은 전부 다음 단계의 몫입니다.

---

## 4. 검증 + 이슈 문서 (수정은 다른 세션)

검증 명령은 **이슈를 발견해도 코드를 고치지 않고 `docs/tasks`에 이슈 문서만 남긴 뒤 끝납니다.** 수정은 다른 탭의 새 세션이 그 문서를 받아 수행합니다. 플랜 → 구현을 문서로 나눈 것과 같은 구조이며, 검증 세션의 컨텍스트에 수정 작업이 섞이지 않고 사람이 이슈를 한 번 읽고 수정 여부를 정할 수 있습니다.

| 검증 대상 | 명령 | 입력 문서 | 이슈 파일 | 검증 수단 |
|---|---|---|---|---|
| backend API (먼저) | `/task-verify` | `api-verify.md` | `api-issue-v{N}.md` | `curl` |
| frontend 화면 (나중) | `/task-verify` | `playwright.md` | `playwright-issue-v{N}.md` | `mcp__playwright__*` |

명령 하나가 두 문서를 순서대로 검증하고, `.claude/commands/task-verify.md`에 있습니다. 규칙 본문은 루트 `CLAUDE.md`의 "검증→수정 자동 루프" 절이 소유합니다. backend jar는 한 번만 `내리기 → 빌드 → 띄우기` 하고 두 단계가 함께 씁니다. **API 단계에 이슈가 있으면 UI 단계는 보류합니다**(원인이 API인 이슈가 화면 이슈로 섞이지 않게). 문서가 없는 단계는 자동으로 생략합니다(프론트 전용이면 API 단계 생략).

### 실행 전 확인

- **UI 검증은 MCP Playwright가 연결된 대화형 세션에서 실행합니다.** headless(`claude -p`) 세션에는 프로젝트 스코프 MCP 서버의 신뢰 승인이 적용되지 않아 `mcp__playwright__*` 도구가 없고, 그 상태로는 검증이 "도구가 없어 못 함"으로 조용히 끝납니다. 도구가 안 보이면 `claude mcp list`로 `playwright` 상태를 확인하고, `⏸ Pending approval`이면 최초 신뢰 승인 후 세션을 재시작합니다.
- **DB 스키마 적용은 사람 몫입니다**(2단계 참조). 개발 서버·backend 기동은 AI가 합니다.
- **API 검증은 쓰기 요청을 보냅니다.** `backend/.env`의 `DB_URL`이 **로컬 DB**여야 하며, 아니면 AI가 쓰기 시나리오를 실행하지 않고 멈춥니다.

### 4-1. 기본 — 검증 + 이슈 문서

```
/task-verify
```

덩어리 폴더 작업이면 `/task-verify {덩어리-slug}`처럼 slug를 붙입니다. 한쪽만 돌리려면 `api` 또는 `ui`, 시나리오만 고르려면 번호를 줍니다(`/task-verify api`, `/task-verify ui E1, E5, E10`, `/task-verify A1, A3`). API 이슈가 있어도 UI까지 돌리려면 `UI도`를 붙입니다.

| | 이슈 없을 때 | 이슈 있을 때 |
|---|---|---|
| 결과 | "이슈 없음" 보고 후 종료 | `{playwright,api}-issue-v{N}.md` 생성 후 종료, 보고에 수정 명령 제시 |
| 라운드 번호 `N` | — | 기존 이슈 파일의 최대 번호 + 1 (없으면 1) |
| 같은 이슈 재현 | — | 직전 라운드 파일과 대조해 보고에 "근본 원인 의심" 표시 |

`/task-verify`는 매 실행 시작에 `내리기 → 빌드 → 띄우기`를 하므로, 수정 후 재검증할 때 별도로 재빌드할 필요가 없습니다.

### 4-2. 이슈 수정 — 다른 탭의 새 세션

보고에 나온 명령을 새 탭에 붙여넣습니다. 번호를 생략하면 같은 위치에서 가장 큰 번호의 이슈 파일을 씁니다.

```
/task-autopilot docs/tasks/playwright-issue-v1.md
```

```
/task-autopilot docs/tasks/api-issue-v1.md
```

수정 세션은 코드를 고치고 이슈 파일의 **조치 상태**를 갱신하며, backend 변경이 있으면 빌드까지 합니다. 재검증은 하지 않으므로 끝나면 4-1 명령을 다시 실행합니다. 이슈가 사라질 때까지 4-1 ↔ 4-2를 반복합니다.

### 4-3. 선택 — 자동 수정 루프 (`자동수정`)

탭을 옮기는 번거로움 없이 맡기고 싶을 때만 인자에 `자동수정`을 붙입니다.

```
/task-verify 자동수정
```

검증 → 이슈 파일 작성 → 수정 세션 자동 호출(headless) → 재검증을 반복하며, 이슈가 없어짐 / 같은 이슈 재현 / 3라운드 초과 중 하나에서 멈춥니다. 수정 세션은 코드 수정만 하고, 빌드·재기동은 검증 세션이 합니다(headless 세션은 `gradlew`가 승인 거부됩니다). 토큰 사용이 크므로 기본으로 쓰지 않습니다.

### 검증 산출물

| 파일 | 언제 생기나 | 내용 |
|---|---|---|
| `docs/tasks/playwright-issue-v1.md` | UI 검증 첫 라운드에서 이슈 발견 시 | 재현 절차 / 기대 동작 / 실제 동작 / 관련 파일·API / 추정 원인 / 조치 상태 |
| `api-issue-v1.md`, `-v2.md`… | API 검증에서 이슈 발견 시 | 재현 curl / 기대 응답 / 실제 응답 / 관련 파일·API / 추정 원인 / 조치 상태. 이전 라운드 파일은 지우지 않습니다 |
| `playwright-issue-v2.md`, `-v3.md` | 재검증 라운드에서 또 나올 때 | 위와 동일. **이전 라운드 파일은 지우지 않습니다** — 같은 이슈가 반복되는지 대조하는 근거입니다 |
| `/tmp/{playwright,api}-fix-v{N}.log` | `자동수정` 실행 시 | 수정 세션이 무엇을 했는지 |

---

## 5. 리뷰 + 수정

커밋하기 전에 대기 중인 변경(`git status` / `git diff`)을 리뷰하고, 지적을 처리합니다. 두 명령은 저장소의 `.claude/commands/`(`task-review.md`·`task-fix-review.md`)에 있는 프로젝트 슬래시 명령입니다. **리뷰 세션과 수정 세션은 나눕니다** — 지적한 세션이 스스로 고치면 자기 판단을 다시 검토하지 못합니다.

### 5-1. 리뷰

```
/task-review
```

기준 스펙을 지정하려면 인자로 넘깁니다(없으면 `docs/tasks/`에서 이번 변경과 맞는 `backend.md`·`frontend.md`를 찾습니다).

```
/task-review docs/tasks/{덩어리-slug}/backend.md
```

소스는 고치지 않고 심각도 순 지적 목록만 냅니다. 보고 맨 위에 `요약: HIGH n · MEDIUM n · LOW n · INFO n (총 n건, 건너뜀 n건) · 미확인 n건` 한 줄이 붙고(`총`은 코드에서 발견한 지적만, 확인하지 못한 항목은 `미확인`), 등급은 HIGH(커밋 전 필수 수정) / MEDIUM(고치는 편이 좋음) / LOW(영향 작음) / INFO(코드 변경 불필요) 네 단계로 고정입니다. 지적 목록은 `docs/tasks/review-latest.md`에도 저장됩니다(인계 파일, 매 리뷰마다 덮어씀 — 지적이 0건이어도 덮어써서 지난 리뷰가 남지 않게 합니다). 지적 0건이라도 스펙 대조·하드 규칙·동작 추적·기존 판정 네 가지를 근거 표로 보여야 "지적 없음"이 선언되고, 확인 못 한 것이 있으면 "지적 없음(미확인 n건 제외)"로 표기합니다.

### 5-2. 지적 처리

리뷰를 마친 뒤 **새 세션에서 인자 없이** 실행하면 `docs/tasks/review-latest.md`의 지적을 읽어 처리합니다. `/task-fix-review`는 인계 파일의 요약 건수와 판정한 지적 수를 대조해 누락을 확인합니다. 일부 지적만 처리하려면 그 목록을 인자로 붙여넣어도 됩니다(인자가 우선).

```
/task-fix-review
```

지적마다 코드를 직접 읽어 실제 결함인지 판정하고, 필요한 것만 고칩니다. 수정 안 한 지적은 이유를 보고합니다. backend를 고쳤으면 `./gradlew build`까지 돌리고, frontend 빌드·브라우저 검증은 하지 않습니다.

### 5-3. 반복 자동화 — `/task-review-loop`

HIGH·MEDIUM이 0이 될 때까지 5-1과 5-2를 손으로 번갈아 돌리는 대신, 한 번의 실행으로 반복합니다.

```
/task-review-loop
/task-review-loop docs/tasks/{덩어리-slug}/backend.md
```

리뷰 서브에이전트와 수정 서브에이전트를 번갈아 호출하므로 리뷰·수정 컨텍스트 분리는 유지됩니다(IDE 탭을 자동으로 여는 것은 아닙니다). 안전장치는 검증 루프와 같습니다 — 최대 3라운드, 같은 지적이 연속 반복되면 중단, 수정이 하나도 없으면 중단. 리뷰 에이전트는 opus, 수정 에이전트는 sonnet(복잡한 지적은 opus)으로 고정되어 세션 모델과 무관합니다. LOW·INFO는 수정하지 않고 커밋도 하지 않으며 추천 커밋 메시지만 냅니다. 서브에이전트를 여러 번 띄우므로 토큰 소모가 크니, HIGH·MEDIUM이 많은 큰 변경에 씁니다.

### 판정 기록 — `docs/tasks/review-decisions.md`

`/task-fix-review`는 지적마다 판정(수정함 / 수정 안 함)·근거·재지적 허용 조건을 이 파일 한 곳에 행으로 추가합니다. 스펙이 하위 폴더에 있어도 위치는 같고, 덩어리는 표의 칸으로 구분합니다. 덩어리 칸에는 `docs/tasks` 바로 아래 **최상위 폴더 이름**만 적습니다(`pg-confirm-recovery/07-review-followup-3`의 스펙이어도 `pg-confirm-recovery`) — 리뷰 후속 스펙이 새 하위 폴더로 생겨도 재지적 차단과 라운드 번호가 이어지게 하기 위해서입니다. 다음 `/task-review`는 이 파일을 먼저 읽어 **이미 판정된 지적을 다시 내지 않습니다**(대상 코드가 다시 바뀌었거나 허용 조건에 해당하면 예외).

> **이 기록은 로컬에만 있습니다.** `docs/tasks/*`가 `.gitignore` 대상이라 커밋되지 않으므로, 재지적을 막는 효과는 그 파일이 있는 PC의 세션에서만 생깁니다. 다른 사람이 같은 변경을 리뷰하면 기록 없이 처음부터 진행합니다. 작업 단위의 휘발성 산출물로 둔 것이 의도입니다.

---

## 자주 겪는 상황

**"수정했다는데 같은 이슈가 또 나온다"**

backend 코드가 바뀌었는데 jar를 재빌드·재기동하지 않으면 수정 전 코드가 그대로 떠 있습니다. `/task-verify`는 실행할 때마다 `내리기 → 빌드 → 띄우기`를 하므로 보통은 재실행만으로 해소됩니다. 그런데도 반복되면(`/task-verify`가 "근본 원인 의심"으로 표시) 수동으로 기동 시각과 jar 수정 시각을 비교합니다.

```bash
grep 'Started .*ApiApplication' /tmp/ceo-api.log   # 프로세스가 뜬 시각
ls -la backend/ceo-api/build/libs/                 # jar가 만들어진 시각
```

jar mtime이 더 나중이면 실행 중에 덮어쓴 것입니다. `내리기 → 빌드 → 다시 띄우기` 순서로 해소합니다.

**"UI 검증이 보류됐다고 나온다"**

`/task-verify`는 API 단계에 이슈가 있으면 UI 단계를 실행하지 않습니다. API가 깨진 채 화면을 검증하면 원인이 API인 이슈가 화면 이슈로 섞이기 때문입니다. `api-issue-v{N}.md`를 먼저 수정하고 `/task-verify`를 다시 실행합니다. API 이슈와 무관하게 화면까지 보고 싶으면 `/task-verify UI도`를 씁니다.

**"검증 도중 요청이 타임아웃되는데 어떤 건 정상 응답한다"**

실행 중 재빌드로 톰캣 워커 스레드가 죽은 신호입니다. 루트 `CLAUDE.md`의 "backend가 간헐적으로 응답하지 않을 때" 절을 따릅니다.

**"화면은 뜨는데 목록이 비어 있다"**

신규 기능은 백필이 없어 정상적으로 빈 목록이 나옵니다. 버그가 아니며, `playwright.md`의 "테스트 데이터 준비" 표대로 데이터를 먼저 만들어야 합니다.

**"backend가 부팅되지 않는다"**

`Schema-validation` 오류면 DB 스키마 드리프트입니다. 에러에 찍힌 컬럼 하나만 고치지 말고 `schema.sql`과 실제 테이블을 통째로 대조합니다 — 하나 고치면 다음 컬럼에서 또 실패합니다.

---

## 참고 문서

| 문서 | 내용 |
|---|---|
| 루트 `CLAUDE.md` | 저장소 공통 규칙, 검증→수정 자동 루프의 상세 절차, backend 실행·빌드 규칙 |
| `backend/CLAUDE.md`(색인)·`backend/docs/conventions/*.md`(주제별 상세)·`backend/AGENTS.md` | backend 컨벤션 |
| `frontend/{admin,ceo}/CLAUDE.md` | frontend 앱별 컨벤션 |
| `docs/domain/{도메인}.md` | 주문·쿠폰·포인트·등급 등 도메인 비즈니스 규칙 |

## 결정 경위

이 문서가 소유한 규칙이 **왜 지금 모양이 됐는지**를 결정 단위로 적습니다. 본문은 현재 규칙만 담고, "예전에는 어땠고 왜 바뀌었는가"는 이 절에만 둡니다. 이 절은 항상 문서의 마지막 `##` 절이며, 항목은 번호 순입니다. 작성 규칙은 루트 `CLAUDE.md`의 "규칙 문서 개정 규칙" 절에 있습니다.

<a id="decision-0066"></a>

### 0066. 결정 전용 디렉터리(docs/adr)를 없애고 결정 경위를 소유 문서의 `## 결정 경위` 절로 흡수한다

- 상태: 채택
- 결정 커밋: `6f805ac70` (2026-10-27)
- 대체한 결정: —

#### 맥락

규칙 문서 본문에 지난 규칙과 바뀐 규칙이 취소선·이력 꼬리표로 겹겹이 쌓이자(2026-10-12 기준 43개 문서 663줄), 이력을 결정 단위로 걷어 `docs/adr/NNNN-{slug}.md` 파일 54개로 옮겼고, 이후 65개까지 늘었습니다. 본문은 현재 규칙만 담는다는 원칙은 효과가 있었지만, 결정 파일이 그 규칙을 소유한 문서와 떨어져 있어 문제가 생겼습니다.

- 같은 규칙의 현재 모습(`AGENTS.md`)과 경위(`docs/adr`)가 다른 디렉터리에 있어, 규칙을 고칠 때 두 곳을 함께 갱신해야 했습니다.
- 결정마다 파일·색인 행·상태 문구를 손으로 맞추는 비용이 들었습니다(색인과 파일의 "결정 커밋" 자리표시자가 어긋나는 리뷰 지적이 반복됨).
- `docs/domain`처럼 "주제 하나 = 문서 하나"로 찾는 다른 문서들과 구조가 달랐습니다.

#### 이전 규칙

결정 경위는 `docs/adr/NNNN-{slug}.md`에 결정 1건 = 파일 1개로 적고, `docs/adr/README.md`가 색인·작성 규칙·잔존 이력 검사 명령을 소유했습니다. 대체된 결정은 본문을 지우지 않고 상태만 바꿨습니다.

#### 결정

| 항목 | before | after |
|---|---|---|
| 결정 경위 위치 | `docs/adr/NNNN-{slug}.md` 65개 + `README.md` 색인 | 규칙을 소유한 `AGENTS.md`·`docs/domain/*.md`·`docs/workflow/README.md`의 마지막 `## 결정 경위` 절 |
| 번호·앵커 | 파일명 번호, 파일 경로 링크 | 번호 유지, `<a id="decision-NNNN">` 앵커 링크 |
| 대체된 결정 | 본문 전체 유지 | "결정" 절 요약(before/after 표)만 유지, 원문은 git 이력 |
| 영향받은 문서 절 | 결정마다 있음 | 삭제 — 결정이 소유 문서 안에 있으므로 불필요 |
| 색인 | `docs/adr/README.md` | 없음 — 번호는 `git grep 'id="decision-'`로 찾음 |
| 작성 규칙·잔존 검사 | `docs/adr/README.md` | 루트 `CLAUDE.md`의 "규칙 문서 개정 규칙" 절. 검사는 `## 결정 경위` 절을 제외 |
| 재생성 방지 | 없음 | `.claude/settings.json` PreToolUse 훅이 `docs/adr/` 쓰기를 차단 |

결정 65개의 소유 문서 배치는 다음과 같습니다.

| 소유 문서 | 결정 번호 |
|---|---|
| `backend/AGENTS.md` | 0005·0006·0008·0010·0013·0014·0016·0017·0018·0020·0022·0025·0029·0030·0034·0035·0036·0037·0038·0040·0042·0049 |
| `backend/application-core/AGENTS.md` | 0007·0009·0012·0015·0024·0026·0027·0033·0043·0046·0048·0054·0056·0057 |
| `backend/domain/AGENTS.md` | 0001·0041 |
| `backend/infrastructure/jpa/AGENTS.md` | 0002·0004·0028·0031·0032·0039·0044·0047 |
| `backend/infrastructure/persistence/AGENTS.md` | 0045·0052 |
| `backend/infrastructure/mybatis/AGENTS.md` | 0053 |
| `backend/infrastructure/mysql/AGENTS.md` | 0051 |
| `backend/infrastructure/file-storage/AGENTS.md` | 0021 |
| `backend/infrastructure/oauth/AGENTS.md` | 0050 |
| `backend/api-common-module/AGENTS.md` | 0003 |
| `backend/security-core/AGENTS.md` | 0011·0019·0023 |
| `docs/domain/payment.md` | 0055·0059·0060·0061·0062·0063·0064·0065 |
| `docs/domain/point.md` | 0058 |
| `docs/workflow/README.md` | 0066 |

#### 근거

- 규칙과 그 경위가 한 문서에 있으면 규칙을 고칠 때 경위도 같은 diff에서 갱신됩니다.
- 앵커를 `decision-NNNN`으로 고정하면 제목을 고쳐도 링크가 깨지지 않고, 번호는 기존 결정과 이어지므로 커밋 메시지·리뷰 기록의 번호 언급이 그대로 유효합니다.
- 결정 경위를 `CLAUDE.md`에 두지 않는 이유는 매 세션 자동으로 읽히는 파일이라 이력이 컨텍스트를 잡아먹기 때문입니다.

#### 결과·감수한 손실

- `docs/adr/README.md`의 "원문 표기 → ADR 대응표"(정리 전 이력 꼬리표로 검색하던 사람을 위한 표)와 전체 색인 표는 옮기지 않았습니다. git 이력에 남습니다.
- 대체된 결정 14개(0004·0007·0008·0009·0010·0011·0013·0014·0017·0026·0027·0028·0034·0045)는 맥락·근거·이전 규칙 절이 소유 문서에서 빠졌습니다. 각 항목의 "원문" 줄이 git 이력의 경로를 가리킵니다.
- 결정 경위 절이 붙으면서 소유 문서가 길어졌습니다(`backend/AGENTS.md`·`application-core/AGENTS.md`·`jpa/AGENTS.md`·`docs/domain/payment.md`). 절은 항상 문서 끝에 있으므로 현재 규칙을 읽는 데는 영향이 없습니다.
- `docs/tasks/`(커밋 대상 아님)의 옛 스펙·리뷰 기록에 남은 `docs/adr/...` 경로는 고치지 않았습니다.

<a id="decision-0069"></a>

### 0069. 플랜 세션은 승인 뒤 `docs/tasks` 문서만 쓰고 구현하지 않는다

- 상태: 채택
- 결정 커밋: 커밋 전 (2026-12-14)
- 대체한 결정: —

#### 맥락

`/oh-my-claudecode:omc-plan`으로 쿠폰·주문 비관적 락 플랜을 쓴 세션이, 승인 창(`ExitPlanMode`) 응답의 "You can now start coding" 문구를 구현 지시로 받아들여 소스·테스트·규칙 문서 21개 파일을 직접 고쳤습니다. 사용자는 플랜 세션에서는 `docs/tasks` 문서만 받고, 다른 탭의 새 세션에서 `/oh-my-claudecode:autopilot`으로 구현하는 흐름을 쓰고 있었습니다. 변경은 모두 되돌렸습니다.

#### 이전 규칙

"단계마다 세션을 새로 여는 것을 권장"한다는 안내만 있었고, 플랜 세션이 승인 뒤 어디서 멈추는지는 규칙으로 정해져 있지 않았습니다. OMC plan 스킬은 승인 뒤 `ralph`·`team` 실행을 안내합니다.

#### 결정

| 항목 | before | after |
|---|---|---|
| 플랜 승인 뒤 플랜 세션의 일 | 정해져 있지 않음 | `docs/tasks` 산출물 작성 후 종료 |
| `ExitPlanMode` 승인의 의미 | 해석에 맡김 | 플랜 승인일 뿐 구현 승인이 아님 |
| 플랜 세션이 쓸 수 있는 파일 | 정해져 있지 않음 | 플랜 파일과 `docs/tasks/` 산출물만 |
| 규칙 문서(`CLAUDE.md`·`AGENTS.md`·`docs/domain`) 갱신 | 플랜 세션도 할 수 있었음 | `docs/tasks` 문서에 적어 구현 세션에 넘김 |
| OMC plan 스킬의 실행 단계 | 따를 수 있었음 | 이 규칙이 우선 |

#### 근거

- 플랜을 쓴 컨텍스트가 구현까지 하면, 플랜의 판단이 검토 없이 코드로 굳습니다. 구현을 새 세션으로 나눠야 `docs/tasks` 문서가 실제로 인계 문서 역할을 합니다.
- 사용자가 탭을 나눠 플랜과 구현을 병행하는 흐름에서는, 플랜 세션이 같은 워킹트리를 고치면 구현 세션의 작업과 충돌합니다.

#### 결과·감수한 손실

- 작은 작업도 플랜 → 새 세션 구현으로 두 번 시작해야 합니다. 곧바로 구현하려면 plan 계열 명령을 쓰지 않습니다.

<a id="decision-0072"></a>

### 0072. backend API 실호출 검증을 `/task-verify-api`와 `api-verify.md`로 분리한다

- 상태: 채택
- 결정 커밋: 커밋 전 (2026-12-14)
- 대체한 결정: —

#### 맥락

frontend는 `playwright.md`와 검증→수정 루프가 있었지만, backend는 `./gradlew build`(mock 기반 단위 테스트·ArchUnit)뿐이라 "jar가 스펙대로 응답하는가"를 확인하는 명령이 없었습니다.

#### 이전 규칙

backend 검증 전용 산출물·명령이 없었고, 실호출 확인은 필요할 때 수동으로 했습니다.

#### 결정

| 항목 | before | after |
|---|---|---|
| backend 실호출 검증 산출물 | 없음 | 플랜 세션이 `docs/tasks/api-verify.md` 작성(backend API 변경이 있을 때) |
| 검증 명령 | 없음 | `/task-verify-api` (jar 기동 + curl, 이슈는 `api-issue-v{N}.md`) |
| 구현 세션의 API 실호출 | 규정 없음 | 하지 않음. "API 실호출 검증은 별도 세션 대상"으로 보고 |
| 수정 세션 | — | 기본은 다른 탭에서 `/task-autopilot`, 자동 토스는 `자동수정` 지정 시에만([결정 0073](#decision-0073)). 빌드·재기동·curl은 대화형 세션 |

#### 근거

- Playwright 루프와 같은 구조(검증은 대화형, 수정만 headless 토스, 3라운드 한도, 반복 이슈 중단)로 맞추면 규칙을 하나 더 배울 필요가 없습니다.
- headless 세션은 `gradlew`가 승인 거부되므로 빌드·재기동을 수정 세션에 맡길 수 없습니다.

#### 결과·감수한 손실

- 검증이 로컬 DB에 쓰기 요청을 보내므로 `DB_URL` 확인이 전제입니다. 시드·스키마 준비는 여전히 사람 몫입니다.

<a id="decision-0073"></a>

### 0073. 검증 명령은 이슈 문서만 남기고 수정은 다른 세션이 하며, 자동 수정은 옵션으로 둔다

- 상태: 채택
- 결정 커밋: 커밋 전 (2026-12-14)
- 대체한 결정: —

#### 맥락

기존 UI 검증 규칙은 "이슈를 발견해도 사람에게 넘기고 멈추지 않고, 수정 세션을 headless로 자동 토스해 최대 3라운드 반복"이었습니다. [결정 0072](#decision-0072)에서 backend API 검증을 같은 구조로 추가했습니다. 그런데 headless 세션은 `gradlew`가 승인 거부되어 수정 뒤 빌드·재기동을 검증 세션이 대신해야 했고, 자동 루프는 토큰 사용이 크며 검증 세션 컨텍스트에 수정 결과가 섞였습니다.

#### 이전 규칙

| 항목 | before |
|---|---|
| 검증 세션의 이슈 처리 | 수정 세션 자동 토스 → 재검증, 최대 3라운드 |
| UI 검증 시작 방법 | 채팅에 붙여넣는 문장 |

#### 결정

| 항목 | before | after |
|---|---|---|
| 검증 세션의 기본 동작 | 이슈 발견 시 수정까지 자동 진행 | 이슈 문서 작성 후 종료, 보고에 수정 명령 제시 |
| 자동 수정 루프 | 항상 | 인자 `자동수정`을 줄 때만 |
| UI 검증 명령 | 문장 붙여넣기 | `/task-verify-ui` |
| 이슈 수정 시작 | 자동 토스(headless) | 다른 탭에서 `/task-autopilot docs/tasks/*-issue-v{N}.md` |
| `/task-autopilot` 입력 | `backend.md`·`frontend.md` | 위에 더해 `*-issue-v{N}.md` |
| 라운드 번호 | 루프 안에서 1부터 | 기존 이슈 파일 최대 번호 + 1 |

#### 근거

- 플랜 → 구현을 "문서 → 별도 세션"으로 나눈 [결정 0069](#decision-0069)와 같은 구조로 맞춰, 검증도 문서를 인계 매체로 씁니다.
- 수정을 대화형 세션에서 하면 빌드·재기동 제약(headless 승인 거부)이 사라집니다.
- 사람이 이슈를 읽고 수정 여부를 정할 수 있습니다.

#### 결과·감수한 손실

- 라운드마다 사람이 탭을 옮겨 수정 명령을 붙여넣어야 합니다. 이 번거로움을 피하려면 `자동수정`을 씁니다.
- "같은 이슈 재현" 판정은 자동 중단이 아니라 보고에 표시하는 것으로 바뀌었습니다.

<a id="decision-0074"></a>

### 0074. UI·API 검증 명령을 `/task-verify` 하나로 통합한다

- 상태: 채택
- 결정 커밋: 커밋 전 (2026-12-14)
- 대체한 결정: — ([결정 0072](#decision-0072)·[결정 0073](#decision-0073)의 명령 이름만 바뀌고 규칙은 유지)

#### 맥락

`/task-verify-ui`와 `/task-verify-api`를 따로 돌리면 세션을 두 번 열어야 했고, 두 명령이 각각 backend jar를 `내리기 → 빌드 → 띄우기` 해 같은 빌드를 반복했습니다. API가 깨져 있어도 UI 검증이 먼저 돌아 원인이 API인 이슈가 Playwright 이슈로 기록됐습니다.

#### 이전 규칙

| 항목 | before |
|---|---|
| 검증 명령 | `/task-verify-ui`, `/task-verify-api` 두 개 |
| backend jar 빌드 | 명령마다 1회 |

#### 결정

| 항목 | before | after |
|---|---|---|
| 검증 명령 | 2개 | `/task-verify` 1개 (API → UI 순서) |
| backend jar 빌드 | 명령마다 | 한 실행에 모듈당 1회 |
| API 이슈가 있을 때 UI | 별개로 실행 | 보류(`UI도` 인자로 강제 실행) |
| 이슈 파일 | `api-issue-v{N}.md`·`playwright-issue-v{N}.md` | 변경 없음(분리 유지) |
| 기본 동작·`자동수정` 루프·라운드 번호 | 규칙 존재 | 변경 없음 |

#### 근거

- 이슈 파일을 분리해 두면 `/task-autopilot {이슈 파일}` 입력과 라운드 번호 규칙이 그대로 유지됩니다.
- API 선행 검증이 화면 이슈의 원인 오판을 줄입니다.

#### 결과·감수한 손실

- 한 세션에 curl 출력과 Playwright 스냅샷이 함께 쌓여 컨텍스트가 커집니다. 명령 본문에 응답 필드만 인용하고 스냅샷은 필요할 때만 찍도록 적었습니다.

<a id="decision-0075"></a>

### 0075. `/task-autopilot`은 인자 없이 실행하면 backend → frontend를 순서대로 구현한다

- 상태: 채택
- 결정 커밋: 커밋 전 (2026-12-14)
- 대체한 결정: —

#### 맥락

backend와 frontend 구현을 각각 새 탭에서 `/task-autopilot backend`, `/task-autopilot frontend`로 시작해야 했습니다. 두 단계는 항상 이 순서로 이어지고, frontend는 구현 전에 실제 컨트롤러와 API를 대조하므로 backend 직후에 이어서 하는 편이 정확합니다.

#### 이전 규칙

| 항목 | before |
|---|---|
| 구현 명령 | 문서마다 `/task-autopilot backend`, `/task-autopilot frontend`를 따로 실행 |

#### 결정

| 항목 | before | after |
|---|---|---|
| 인자 없음·`all`·`{slug}` | 후보 경로 제시 후 종료 | `backend.md` → `frontend.md` 순서로 있는 문서만 실행 |
| `backend`·`frontend`·이슈 파일·경로 인자 | 해당 문서 하나 | 변경 없음 |
| autopilot 호출 | 문서당 1회 | 문서당 1회 유지(두 문서를 한 호출에 넘기지 않음) |
| backend 빌드 실패 시 | — | frontend를 시작하지 않고 멈춤 |
| 추천 커밋 메시지 | 1개 | backend용·frontend용 2개 |

#### 근거

- 호출을 나누면 두 번째 호출의 컨텍스트가 backend 작업 내역으로 부풀지 않고, 요약만 넘길 수 있습니다.
- 병렬 실행은 하지 않습니다. frontend가 backend의 실제 계약에 의존하고, headless 세션은 `gradlew`가 승인 거부되어 쓸 수 없습니다.

#### 결과·감수한 손실

- 한 세션이 두 구현을 이어서 하므로 세션이 길어집니다. 이 점이 부담이면 `backend`·`frontend` 인자로 나누어 실행합니다.

<a id="decision-0081"></a>

### 0081. plan·task 세션은 응답 끝에 다른 탭 명령을 적고, Stop 훅이 이를 강제한다

- 상태: 채택
- 결정 커밋: 커밋 전 (2026-12-15)
- 대체한 결정: —

#### 맥락

세션을 단계마다 새 탭으로 나누므로([결정 0069](#decision-0069)), 한 단계가 끝나면 사람이 다음 명령을 이 문서에서 찾아 붙여넣어야 했습니다. plan 세션과 `/task-verify`의 이슈 있음 경우만 다음 명령을 적었고, `/task-autopilot`·`/task-review`·`/task-fix-review`·`/task-review-loop`는 적지 않았습니다.

#### 이전 규칙

| 항목 | before |
|---|---|
| 다음 명령 지시 | plan 세션(루트 `CLAUDE.md`)과 `/task-verify`의 이슈 있음 경우만 |
| 형식 | 세션마다 제각각 |
| 강제 | 없음(지시만) |

#### 결정

| 항목 | before | after |
|---|---|---|
| 대상 세션 | plan, `/task-verify`(이슈 있음) | plan 계열과 모든 `/task-*` |
| 형식 | 제각각 | `**다른 탭에서 실행할 명령**` 줄 + 코드 블록, 없으면 `다음 명령 없음: {사유}` |
| 결과별 명령 | 흩어져 있음 | 이 문서의 "세션 종료 시 다음 명령" 표가 소유 |
| 강제 | 없음 | Stop 훅 `next-command-guard.py`가 빠지면 한 번 돌려보냄 |

#### 근거

- 지시만으로는 보고가 길어지면 끝 블록이 빠집니다. 훅은 모델의 기억이 아니라 transcript를 보고 판정하므로 빠뜨림을 잡습니다.
- 판정 기준을 "마지막 슬래시 명령"으로 두어, 일반 대화 세션에는 영향이 없게 했습니다.
- `다음 명령 없음:` 줄을 탈출구로 두어, 질문 대기·실패 중단처럼 다음 단계가 없는 경우에 거짓 명령을 지어내지 않게 했습니다.

#### 결과·감수한 손실

- 대상 명령으로 시작한 세션은 이어지는 대화 턴에도 검사가 걸립니다. 잡담 턴에도 `다음 명령 없음:` 한 줄이 필요할 수 있습니다.
- 훅은 한 턴에 한 번만 막습니다(`stop_hook_active`). 다시 쓴 응답에도 블록이 없으면 그대로 종료됩니다.
- 훅 설정은 세션을 새로 열어야 반영됩니다.
