# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

이 파일은 **리포지토리 전체에 적용되는 공통 규칙**을 담습니다. 각 영역의 고유 컨벤션은 아래 문서를 참조합니다.

- backend 고유 컨벤션: `backend/CLAUDE.md`(자동으로 읽히는 색인) → 주제별 상세판 `backend/docs/conventions/*.md`, `backend/AGENTS.md` 및 각 모듈의 `AGENTS.md`
- frontend 고유 컨벤션: `frontend/{admin,ceo}/CLAUDE.md`(web은 고유 규칙이 없어 `frontend/web/AGENTS.md`), 각 앱의 `AGENTS.md` 및 `src/` 하위 디렉터리별 `AGENTS.md`

## AI 규칙

이 문서의 모든 경로와 명령 실행 위치는 **리포지토리 루트 기준**으로 표기합니다. 리포지토리 루트에는 `package.json`도 `gradlew`도 없으므로, 빌드·개발 서버·테스트 명령은 반드시 해당 앱/모듈 디렉터리(`frontend/{web,admin,ceo}` 또는 `backend`)로 이동한 뒤 실행합니다. 세션의 현재 작업 디렉터리가 루트가 아닐 수 있으므로, 명령 실행 전 현재 위치를 확인합니다.

**모든 응답은 한국어로 작성합니다.** 명령어에 대한 답변뿐 아니라 plan 모드·분석·의견 제시·진행 보고·요약·질문 창(`AskUserQuestion`)의 질문과 선택지까지 전부 포함하며, 사용자가 영어로 질문하거나 인용한 입력(커밋 메시지·로그 등)이 영어여도 마찬가지입니다. 영어로 두는 것은 코드 식별자·명령어·경로·에러 메시지 원문·고유명사뿐입니다. 서브에이전트에 작업을 위임할 때도 결과를 한국어로 보고하도록 지시합니다.

명령된 로직을 구현 후, frontend 빌드 테스트(해당 앱 디렉터리의 `npm run build`)는 진행하지 않도록 합니다. backend는 실행 파일(jar)을 만들려면 빌드가 필요하므로 이 제한에서 제외하며, `backend` 디렉터리에서 `./gradlew build`를 실행합니다(아래 [개발 서버 포트](#개발-서버-포트) 참조).

나에게 무언가를 되물어 확인해야 할 때는, 자유 서술형으로 답을 요구하지 말고 **항상 선택지를 체크리스트(선택 가능한 항목 목록) 형태로 제시**하여 내가 키보드로 타이핑하지 않고 마우스 클릭만으로 답할 수 있게 합니다. 즉, 질문이 발생하면 가능한 답안들을 명확한 항목으로 나열해 그중에서 고르도록 하고, 여러 개를 동시에 고를 수 있는 질문이면 다중 선택이 가능함을 함께 알려줍니다.

**구현 세션은 브라우저 검증을 수행하지 않습니다.** frontend 화면/폼/플로우를 구현·수정했더라도 개발 서버를 기동하거나 MCP Playwright로 화면을 조작하지 않습니다. 브라우저 검증은 `docs/tasks/{slug}/playwright.md` 시나리오 문서를 들고 **별도로 요청되는 검증 세션**이 담당합니다.

따라서 구현 작업의 Todo/체크리스트에 다음 항목을 **넣지 않습니다**.

- MCP Playwright 브라우저 검증
- 검증용 개발 서버·backend 앱 기동 및 종료
- 검증 결과 표 작성

플랜 문서나 스펙 문서의 구현 체크리스트에 "구현 후 MCP Playwright 검증 수행" 같은 항목이 남아 있더라도, 구현 세션에서는 이 규칙이 우선합니다. 해당 항목은 검증 세션의 몫이므로 수행하지 말고, 작업 완료 보고에 **"브라우저 검증은 별도 세션 대상"** 이라고만 밝힙니다.

**backend API 실호출 검증(jar 기동 + curl)도 구현 세션의 몫이 아닙니다.** 구현 세션은 `./gradlew build`(단위 테스트·ArchUnit 가드)까지만 수행하고, 완료 보고에 **"API 실호출 검증은 별도 세션 대상"** 이라고만 밝힙니다. 실호출 검증은 `docs/tasks/{slug}/api-verify.md`를 들고 `/task-verify`로 시작하는 별도 검증 세션이 담당합니다(같은 명령이 `playwright.md`의 화면 검증까지 이어서 수행합니다).

## GIT 규칙

NO_COMMIT_OR_ROLLBACK

- **기본 브랜치는 `main`이고, 변경은 main에 직접 커밋·push합니다.** PR·branch protection·필수 체크는 두지 않습니다.
- 명령된 작업(리팩터링/기능 구현 등)이 끝나면, 커밋은 직접 실행하지 않되(NO_COMMIT_OR_ROLLBACK) **추천 커밋 메시지를 항상 함께 제시**합니다. 최근 커밋 로그(`git log`)의 컨벤션(`{type}({scope}): {한글 요약}` 형태, 예: `refactor(naming): ...`, `feat(point): ...`, `style(response): ...`)을 따르고, 본문은 무엇을 왜 바꿨는지(동작 변경 여부 포함) 한국어로 서술합니다. 신설 규칙이 있어 CLAUDE.md/AGENTS.md를 갱신한 경우 그 사실도 본문에 언급합니다.
- 사용자가 명시적으로 commit·push를 요청하면 현재 브랜치에서 확인 질문 없이 바로 진행합니다. 요청 자체가 승인입니다.
- **AI는 브랜치를 만들거나 바꾸지 않습니다**(`git switch`·`git checkout {브랜치}`). 같은 폴더를 여러 탭의 세션이 함께 쓰므로, 한 세션이 브랜치를 바꾸면 다른 탭의 작업 트리가 함께 바뀌어 깨집니다.
- **AI는 git 훅을 건너뛰지 않습니다**(`git commit --no-verify`·`-n`, `git push --no-verify`). `.githooks/pre-commit`이 결제·인가 경로의 통합 테스트 통과 기록을 검사하는 유일한 커밋 전 관문이기 때문입니다. `.claude/settings.json`의 PreToolUse 훅이 이런 명령을 거절합니다. 훅이 커밋을 막으면 리포 루트에서 `python3 backend/scripts/integration_guard.py run`을 통과시킨 뒤 다시 커밋합니다.
- **커밋이 성공하면 그 작업의 `docs/tasks` 문서를 `docs/tasks-archive/{YYYY-MM-DD}-{slug}/`로 옮깁니다.** 지난 스펙이 남아 있으면 다음 세션이 현재 스펙으로 잘못 읽기 때문입니다. 지우지 않는 이유는 두 폴더 모두 커밋되지 않아 복구할 수 없기 때문입니다.
  - 리뷰나 검증이 남은 작업은 옮기지 않습니다. 통과했는지 대화에서 확인되지 않으면 선택지로 묻습니다(`/task-verify`는 통과 기록을 남기지 않습니다).
  - `docs/tasks/{slug}/` 폴더를 통째로 옮깁니다. 여러 덩어리의 목록인 `docs/tasks/README.md`는 마지막 덩어리와 함께 옮깁니다.
  - `review-decisions.md`와 `review-latest.md`는 옮기지 않습니다. 다른 작업과 함께 쓰는 파일입니다.
  - 어느 작업의 문서인지 불확실하면 그대로 두고 보고합니다. 다른 탭의 세션이 쓰는 문서일 수 있습니다. 대상 폴더가 이미 있으면 덮어쓰지 않고 이름 끝에 `-2`를 붙입니다.
  - 경위는 [결정 0138](docs/workflow/README.md#decision-0138)에 있습니다.
- push 뒤에는 GitHub Actions `backend-integration`이 backend 변경이 있을 때 build와 통합 테스트 전체를 돌립니다. merge를 막지 않는 사후 검사이므로, 실패와 복구를 Discord로 알리고(`docs/workflow/README.md`의 "커밋과 push" 절), 실패하면 다음 작업 전에 고치거나 되돌립니다.
- 경위는 [결정 0103](docs/workflow/README.md#decision-0103)에 있습니다.

## 플랜 작성 규칙

작업 플랜을 작성할 때는, 이번 작업으로 인해 새로운 컨벤션이 생기거나 기존 규칙이 바뀌는지 확인하여 루트 및 각 모듈의 `CLAUDE.md`/`AGENTS.md` 문서도 갱신이 필요한지 함께 검토합니다.

브라우저 동작 확인이 필요한 frontend 작업(화면/폼/플로우 구현 및 수정)의 플랜을 작성할 때는, **e2e 검증 시나리오를 `docs/tasks/{slug}/playwright.md` 별도 파일로 작성**합니다. 플랜 본문에 섞지 않고 파일을 분리하는 이유는, 이 문서를 나중에 검증 세션에 그대로 전달하기 위함입니다. 순수 백엔드/설정/리팩터링/문서 등 브라우저 조작이 필요 없는 작업은 이 항목이 면제됩니다. 시나리오는 다음을 포함합니다.

- **검증 대상 화면**: 이번 작업으로 신설·변경되는 화면/폼/플로우를 열거합니다.
- **정상 플로우**: 화면별 주요 정상 동작(생성/수정/조회/삭제 등)을 항목으로 구체적으로 기술합니다.
- **주요 예외 케이스**: 유효성 검증 실패, 권한/의존 데이터 부재, 빈 상태, 에러 토스트 등 확인해야 할 예외 상황을 함께 열거합니다.

이 시나리오는 **작성까지가 플랜 세션의 몫**입니다. 실제 수행은 검증 세션이 담당하므로, 플랜·구현 세션은 시나리오를 실행하지 않습니다(위 "AI 규칙" 참조).

### 플랜 세션은 `docs/tasks` 문서 작성에서 끝납니다 (구현 금지)

**플랜은 `/task-plan`으로 시작합니다.** 이 명령(`.claude/commands/task-plan.md`)은 `oh-my-claudecode:plan`(인자 `합의`면 `ralplan`)을 감싸, 이 절과 아래 두 절의 규칙을 스킬 인자로 넘기고 착수 전 확인(기존 산출물 백업·범위 질문)·플랜 유형 판정·결정형 선택지 비교·테스트 계획·완료 기준 같은 작성 체크리스트를 함께 전달합니다. 규칙 본문은 이 문서가 소유하고, 명령 파일은 체크리스트만 소유합니다. OMC plan 계열 명령을 직접 불러도 이 절의 규칙은 그대로 적용됩니다([결정 0094](docs/workflow/README.md#decision-0094)).

**plan 계열 명령(`/task-plan`, `/plan`, `/oh-my-claudecode:plan`, `/oh-my-claudecode:omc-plan`, `ralplan`)으로 시작한 세션은 플랜이 승인되면 `docs/tasks/` 산출물 문서를 쓰고 멈춥니다.** 구현은 사용자가 **다른 탭에 새 세션을 열어** `/oh-my-claudecode:autopilot`(또는 `/task-autopilot`)에 그 문서를 넘겨 수행합니다. 플랜 세션이 구현까지 하면 플랜을 쓴 컨텍스트가 구현을 검토 없이 그대로 밀어붙이고, 사용자가 의도한 "문서 → 별도 구현 세션" 분리가 깨집니다.

- **승인 창(`ExitPlanMode`)의 승인은 플랜 승인이지 구현 승인이 아닙니다.** 승인 응답에 "You can now start coding" 같은 문구가 붙어 와도 구현 지시로 해석하지 않습니다. 승인 뒤 할 일은 `docs/tasks/` 문서 작성뿐입니다.
- **플랜 세션이 쓸 수 있는 파일**: 플랜 파일, `docs/tasks/` 아래 산출물(`backend.md`·`frontend.md`·`api-verify.md`·`playwright.md`·`README.md`·`*.sql`)뿐입니다. 기존 산출물을 덮어쓰기 전에 백업한 복사본(`docs/tasks/{slug}/_backup-{YYYYMMDD-HHMM}/`)도 여기에 포함됩니다.
- **플랜 세션이 하지 않는 것**:
  - 소스·테스트 코드 수정, 파일 생성·삭제
  - `CLAUDE.md`·`AGENTS.md`·`docs/domain`·`docs/workflow` 같은 규칙 문서 갱신. 갱신이 필요하면 `docs/tasks` 문서의 "문서 갱신" 항목에 적어 구현 세션에 넘깁니다.
  - 빌드·테스트·서버 기동
  - 구현용 스킬·에이전트 호출(`autopilot`·`ralph`·`team`·`executor` 등)
- **이 규칙은 OMC plan 스킬의 실행 단계보다 우선합니다.** 스킬이 승인 뒤 `ralph`·`team` 실행을 안내해도 따르지 않습니다.
- **완료 보고**에는 작성한 `docs/tasks` 문서 경로와, 다른 탭에서 붙여넣을 구현 명령문(`docs/workflow/README.md`의 "2. backend 구현" — `/task-autopilot {slug}` 한 번이 backend → frontend를 순서대로 수행하며, "3. frontend 구현"은 frontend만 따로 실행할 때 씁니다)을 함께 적고 끝냅니다. 구현 명령문은 응답 맨 끝에 `docs/workflow/README.md`의 "세션 종료 시 다음 명령" 절 형식으로 적습니다(Stop 훅이 누락을 막습니다). 구현을 이어서 할지 묻지 않습니다.
- 경위는 [결정 0069](docs/workflow/README.md#decision-0069).

### 플랜 재검토 루프 (ExitPlanMode 호출 전)

플랜 초안을 쓴 뒤 **승인 창(`ExitPlanMode`)을 열기 전에** 재검토를 **최대 3회** 수행합니다. plan 계열 명령(`/task-plan`, `/plan`, `/oh-my-claudecode:plan`, `/oh-my-claudecode:omc-plan`, `ralplan`)에 공통 적용됩니다. 사용자가 승인 창을 보기 전에 플랜의 명백한 결함을 걸러내기 위한 절차입니다.

1. 회차마다 `critic` 에이전트(`oh-my-claudecode:critic`)로 플랜을 검토합니다. 검토 기준은 다음과 같습니다.
   - 플랜이 인용한 파일·클래스·메서드·설정 키가 실제로 존재하는가
   - 이 문서의 규칙(`docs/tasks` 파일명 고정, before/after 비교, 문서 갱신 대상 검토, java 주석 금지, 브라우저 검증 비수행 등)을 어기지 않는가
   - 누락된 호출부·테스트 스텁·가드 테스트·문서 갱신이 없는가
2. **큰 문제가 없으면 즉시 루프를 중단**하고 승인 창으로 넘어갑니다. 큰 문제란 "존재하지 않는 코드 참조, 규칙 위반, 구현을 막는 누락, 동작이 달라지는 오류"입니다. 표현·순서·문체 개선은 큰 문제가 아니므로 반영 여부와 무관하게 루프를 돌리지 않습니다.
3. 큰 문제가 있으면 플랜을 고친 뒤 다음 회차를 진행합니다. **같은 지적이 두 회차 연속 반복되면 근본 원인 문제이므로 루프를 중단**하고 플랜의 "남은 리스크"에 적습니다. 3회 후에도 남은 지적도 같은 곳에 적습니다.
4. 플랜 본문 마지막에 **"재검토 결과" 절**을 추가합니다. 회차 / 지적 사항 / 반영 여부 / 중단 사유를 표로 적고, 첫 회차에서 문제가 없었으면 "1회차 문제 없음으로 중단"이라고 밝힙니다.
5. 재검토는 플랜 파일에 대해서만 수행하며, 소스 수정·빌드·서버 기동은 하지 않습니다(승인 전 변경 금지 원칙 유지).

### 플랜 산출물 문서 (docs/tasks)

`/task-plan`, `/plan`, `/oh-my-claudecode:plan`, `/oh-my-claudecode:omc-plan` 등 **plan 계열 명령으로 작업 플랜을 작성할 때는 작업마다 `docs/tasks/{slug}/` 폴더를 만들고 그 안에 아래 문서를 작성**합니다. 작업이 하나여도 폴더를 만듭니다. 파일명은 접두사 없이 고정입니다.

- **`{slug}`는 작업 내용을 나타내는 영문 소문자 kebab-case 이름**입니다(예: `member-phone-unique`). 사용자가 `{slug}:` 접두사로 지정하면 그 이름을 쓰고, 아니면 플랜 세션이 정해 보고에 밝힙니다. 이름을 되묻지 않습니다. 날짜는 붙이지 않습니다(보관할 때 붙습니다).
- **`docs/tasks/` 바로 아래에는 여러 작업이 함께 쓰는 파일만 둡니다**: `README.md`(덩어리 목록)·`review-decisions.md`·`review-latest.md`와 사용자가 넣어 둔 요구사항 원문.
- 경위는 [결정 0141](docs/workflow/README.md#decision-0141)에 있습니다.

**이 파일명 규칙에는 예외가 없습니다.** plan 계열 명령을 받았으면 사용자가 파일명을 지정하지 않아도 아래 표의 이름으로 작성하며, `{주제}-분석.md`처럼 임의로 지은 파일명을 쓰지 않습니다. 특히 **입력이 요구사항 명세가 아니라 외부 레퍼런스 자료(타사 정책 안내 PDF·경쟁 서비스 화면 캡처·기사 등)여서 "구현 범위가 확정되지 않았다"고 판단되는 경우에도 이 규칙이 그대로 적용됩니다.** 그 자료를 이 저장소에 도입하는 것을 전제로 API·화면 스펙을 작성하는 것이 plan 세션의 일이며, 원문 분석은 별도 파일로 분리하지 않고 각 문서의 근거·배경 절에 녹입니다.

적용 범위(대상 앱·모듈, 어디까지 만들 것인지)가 불분명하면, 임의 판단으로 다른 형태의 산출물을 내지 말고 **선택지를 제시해 먼저 확인합니다**(위 "AI 규칙"의 체크리스트 질문 규칙).

| 파일 | 내용 | 작성 주체 |
|---|---|---|
| `docs/tasks/{slug}/backend.md` | 신규 혹은 변경된 **API 스펙을 상세하게** 작성 | 플랜 세션, 리뷰 항목 세션(`/task-review-item`의 리뷰 기준 문서) |
| `docs/tasks/{slug}/frontend.md` | 화면·컴포넌트·API 연동 등 프론트엔드 구현 스펙 | 플랜 세션, 리뷰 항목 세션(`/task-review-item`의 리뷰 기준 문서) |
| `docs/tasks/{slug}/playwright.md` | **테스트를 진행할 상세 내용**(위 e2e 시나리오 규칙의 그 파일) | 플랜 세션, 리뷰 항목 세션(`/task-review-item`) |
| `docs/tasks/{slug}/playwright-issue-v{N}.md` | 검증 중 발견된 오류 (라운드별) | **검증 세션** |
| `docs/tasks/{slug}/api-verify.md` | backend API 실호출 검증 시나리오(curl) | 플랜 세션, 리뷰 항목 세션(`/task-review-item`) |
| `docs/tasks/{slug}/api-issue-v{N}.md` | API 검증 중 발견된 오류 (라운드별) | **API 검증 세션** |
| `docs/tasks/review-decisions.md` (작업 폴더가 아니라 이 한 곳, 작업은 표의 덩어리 칸으로 구분) | 코드 리뷰 지적별 판정(수정함/수정 안 함)·근거·재지적 허용 조건. 같은 지적의 재등장을 막는 기록 | **리뷰 수정 세션**(`/task-fix-review`가 갱신, `/task-review`가 참조) |

**`docs/review/{YYYY-MM-DD}/`는 프로젝트 리뷰 원문과 처리 상태표(`STATUS.md`)를 두는 폴더이며 커밋합니다.** 리뷰를 작성한 날짜로 폴더를 만들고 그 안에 영역별 파일(`backend.md`·`frontend.md` 등)을 두며, `docs/review/` 바로 아래에는 파일을 두지 않습니다. **문서 형식은 `project-review` 스킬(`.claude/skills/project-review/`)의 양식을 따르고, 프로젝트 전체나 한 영역의 리뷰·개선점 분석을 요청받으면 이 스킬로 진행합니다**([결정 0132](docs/workflow/README.md#decision-0132)). 루트에 `REVIEW-*.md`를 만들지 않습니다. **리뷰 항목은 `/task-review-item`으로 한 세션에 하나씩 처리하고, 원문은 고치지 않은 채 `STATUS.md`의 상태만 바꿉니다**([결정 0133](docs/workflow/README.md#decision-0133)). 프로젝트 리뷰 항목의 처리 상태는 `STATUS.md`가, 커밋 전 코드 리뷰 지적의 판정은 위 표의 `docs/tasks/review-decisions.md`가 소유합니다. 저장소가 공개이므로 리뷰 문서에 비밀번호·키·실제 계정·내부 URL을 적지 않습니다.

위 문서들을 **어떤 명령으로 만들고 소비하는지**는 `docs/workflow/README.md`에 있습니다. 팀에 공유하는 상시 문서이므로 `docs/tasks/`의 휘발성 산출물과 달리 커밋되며, plan 세션이 덮어쓰지 않습니다. 명령문이나 단계 흐름이 바뀌면 그 파일을 갱신합니다.

**모든 plan 산출물 문서(`backend.md`·`frontend.md`·`playwright.md`·`README.md`)는 다음 두 원칙으로 작성합니다.**

- **초보 개발자도 이해할 수 있게 설명합니다.** 이 저장소를 처음 보는 사람이 문서만 읽고 구현할 수 있어야 합니다. 도메인 용어·약어·내부 모듈명은 처음 나올 때 한 줄로 풀어 쓰고, "무엇을 바꾸는지"뿐 아니라 **"왜 바꾸는지"**를 함께 적습니다. 전제 지식을 생략하지 않습니다.
- **변경은 반드시 before / after로 비교합니다.** 기존 동작·코드·API·화면을 바꾸는 항목마다 **변경 전(before)과 변경 후(after)를 나란히** 보여줍니다. 표(`항목 | before | after`) 또는 코드 블록 두 개로 대비하고, 동작이 달라지는지 여부를 명시합니다. 신규 항목은 before를 "없음"으로 표기합니다. 아래 `backend.md`의 "변경 전후 차이" 항목도 이 형식을 따릅니다.

**`backend.md`에는 다음을 빠짐없이 담습니다.**

- 엔드포인트별 **HTTP 메서드 · 경로 · 대상 모듈**(`web-api` / `admin-api` / `ceo-api`)
- **요청**: path·query 파라미터, 요청 본문 필드의 이름·타입·필수여부·유효성 제약
- **응답**: 본문 필드의 이름·타입·의미. 공통 래퍼(`ApiResponse<T>`)와 목록 페이징 형태(`content` / `page` / `size` / `totalElements`)를 명시
- **인증·권한**: 필요한 JWT(`th_web_` / `th_admin_` / `th_ceo_` 계열)와 권한
- **에러 케이스**: 상황별 에러코드(`DomainErrorCode`·`ApplicationErrorCode`·`{Web,Admin,Ceo,Batch}ErrorCode`·`ApiErrorCode` 중 어느 카탈로그의 어떤 상수인지)와 HTTP 상태
- **신규/변경 구분**: 엔드포인트마다 신규인지 기존 변경인지 표시하고, 변경이면 **변경 전후 차이**를 함께 기술
- 도메인 모델·DB 스키마 변경이 있으면 그 내용도 함께 기술

**`frontend.md`에는 다음을 담습니다.**

- 대상 앱(`web` / `admin` / `ceo`)과 라우트·화면 경로
- 신설·변경되는 컴포넌트와 파일 경로
- 폼 스키마·유효성 규칙·에러 메시지
- 호출하는 API와 `backend.md` 스펙의 대응 관계

**`playwright.md`에는** 위 e2e 시나리오 3요소(**검증 대상 화면 / 정상 플로우 / 주요 예외 케이스**)를 담고, 여기에 더해 다음을 명시합니다.

- **사전 조건**: 기동할 개발 서버와 포트, 사용할 계정, 필요한 테스트 데이터
- 시나리오별 **조작 → 기대 결과 → 확인 방법**(어떤 `mcp__playwright__*` 도구로 확인하는지)

**`api-verify.md`에는** backend API를 실제 jar에 호출해 확인할 시나리오를 담습니다. `backend.md`에 신규·변경 엔드포인트가 있으면 함께 작성하고, backend API 변경이 없으면(프론트 전용·문서·리팩터링) 만들지 않고 생략 사유를 보고에 명시합니다.

- **사전 조건**: 기동할 모듈(`web-api` 8080 / `admin-api` 8090 / `ceo-api` 8100), 사용할 계정과 로그인 엔드포인트, 필요한 시드 데이터·스키마 적용 여부
- 시나리오(`A1`~)마다 **요청(메서드·경로·헤더·본문) → 기대 상태코드·응답 필드 → 확인 방법**을 적고, 정상 플로우와 에러 케이스(`backend.md`에 적은 에러코드별 1건 이상)를 함께 열거합니다.
- 쓰기 요청이 있으면 실행 후 DB 상태 확인 방법도 적습니다. 검증은 **로컬 DB에서만** 수행하는 것이 전제입니다.

**검증 중 오류를 발견하면 `playwright.md`에 묻어두지 말고 `docs/tasks/{slug}/playwright-issue-v{N}.md`에 따로 기록합니다.**

- **`{N}`은 검증 라운드 번호**입니다. 첫 검증에서 발견한 오류는 `playwright-issue-v1.md`, 수정 후 재검증에서 또 발견하면 `playwright-issue-v2.md`로 **라운드마다 새 파일**을 만듭니다. 이전 라운드 파일은 지우지 않습니다 — 어떤 이슈가 반복되는지 대조하는 근거이기 때문입니다.
- 한 라운드에서 오류가 여러 건이면 파일을 나누지 않고 그 라운드 파일에 건별 섹션으로 누적합니다.
- 각 항목에는 **재현 절차 / 기대 동작 / 실제 동작 / 관련 파일·API / 추정 원인 / 조치 상태**를 담습니다.
- 이 파일은 **검증 세션의 산출물**입니다. 플랜·구현 세션은 브라우저 검증을 수행하지 않으므로(위 "AI 규칙" 참조) 작성하지 않습니다.
- 작성했으면 작업 완료 보고에 파일 경로를 함께 제시하고, 아래 [검증→수정 자동 루프](#검증수정-자동-루프-검증-세션-전용) 절의 기본 동작(이슈 문서 작성 후 종료, 수정은 다른 세션)을 따릅니다.

**해당 영역의 변경이 없으면 그 문서는 만들지 않고, 어떤 문서를 왜 생략했는지 보고에 명시합니다**(예: 프론트엔드 전용 작업이면 `backend.md` 생략).

### 작업이 여러 기능 덩어리로 나뉠 때 (하위 폴더 배치)

**한 번의 플랜이 서로 독립적으로 구현·검증될 수 있는 여러 기능을 담는다면, 덩어리마다 작업 폴더를 따로 만들어 그 안에 위 표의 파일들을 각각 작성합니다.**

```
docs/tasks/{slug}/{backend,frontend,playwright}.md
docs/tasks/{slug}/schema.sql
docs/tasks/README.md          ← 덩어리 목록·진행 순서·의존 관계
```

**파일명 규칙은 작업이 하나일 때와 같습니다.** 덩어리를 묶는 상위 폴더는 만들지 않습니다. 명령이 `docs/tasks/` 바로 아래 폴더만 작업으로 찾기 때문입니다.

이렇게 나누는 이유는 구현 세션(`/autopilot`)에 **덩어리 하나씩 넘기기 위해서**입니다. 독립적인 기능 5개를 한 벌의 `backend.md`에 담으면 문서가 지나치게 길어지고, 한 덩어리의 스키마 변경이 다른 덩어리의 구현을 막습니다.

덩어리로 나눌 때는 `docs/tasks/README.md`를 함께 작성해 **덩어리 목록·권장 진행 순서·의존 관계·위험도**를 밝힙니다. 순서가 중요한 이유(예: 앞 덩어리의 화면에 뒤 덩어리가 얹힘, 주문 경로 파급)를 함께 적어, 구현 세션이 임의 순서로 착수하지 않게 합니다. 다른 작업의 목록이 이미 있으면 덮어쓰지 않고 그 아래에 절을 추가합니다.

**나누지 않아도 되는 경우**: 기능이 하나거나 서로 강하게 얽혀 함께 구현·검증해야 하면 작업 폴더 하나에 작성하고 `docs/tasks/README.md`는 만들지 않습니다.

파일명이 고정이므로 **같은 slug로 플랜을 다시 작성하면 기존 문서를 덮어씁니다.** 그 폴더에 문서가 이미 있으면 작성 전에 보존 여부를 확인합니다. `docs/tasks/*`는 `.gitignore`로 커밋 대상이 아니어서 git 히스토리에 남지 않으므로, 덮어쓰거나 지우면 복구할 수 없습니다. 커밋까지 끝난 작업의 문서는 `docs/tasks-archive/`로 옮깁니다(위 "GIT 규칙").

**커밋되는 문서와 코드에는 `docs/tasks/{작업}` 경로를 근거로 적지 않습니다.** 커밋되지 않는 파일이라 다른 사람이 열 수 없고, 작업이 끝나면 옮겨지기 때문입니다. 필요한 내용은 그 문서에 직접 적습니다. `docs/tasks`의 사용법을 설명하는 문서(이 문서·`docs/workflow`·`.claude`)는 예외입니다.

## 네이밍 규칙

파일명, 변수명, 함수명 등 모든 네이밍은 최적의 이름을 선택하도록 합니다. 명확하고 의미 있는 이름을 사용하여 코드의 가독성과 유지보수성을 높입니다.

## 주석 규칙

**backend의 `*.java`에는 주석을 쓰지 않습니다.** Javadoc(`/** */`)·라인 주석(`// `)·블록 주석(`/* */`) 전부가 대상이고 main·test를 가리지 않습니다.

설명할 것이 있으면 **처음부터 문서에 씁니다.** 설계 근거·금지 지시·도메인 규칙이 사는 곳은 코드가 아니라 **그 코드를 소유한 모듈의 `AGENTS.md`**(`## 봉인·가드 목록` / `## 코드 주석에서 이관된 설계 근거` 절)와 **`docs/domain/{도메인}.md`** 입니다. 주석으로 먼저 적었다가 나중에 옮기는 것이 아니라, **애초에 그 문서에 적는 것**이 이 규칙입니다. 같은 설명이 주석과 문서 양쪽에 있으면 한쪽만 갱신돼 두 벌이 갈라지기 때문입니다.

- **주석을 되살리지 않습니다.** 새 파일을 쓸 때도, 기존 파일을 고칠 때도 마찬가지입니다. 주석 없는 java 파일은 문서화 누락이 아니라 **의도된 상태**입니다.
- 문서에 적을 때는 **역참조 앵커 3요소**(리포 루트 기준 파일 경로 · 코드 요소명 · 원문 취지)를 채워 어느 코드를 가리키는지 밝힙니다. **줄 번호는 쓰지 않습니다** — 코드가 바뀌면 즉시 틀립니다.
- **주석이 아닌 것을 주석으로 오인해 지우지 않습니다** — ArchUnit `.because("...")` 127건, `@DisplayName` 324개 파일(2026-10-12 실측 — 계속 늘어나는 값이므로 재측정 명령은 `backend/docs/conventions/code-style.md`의 "주석이 아닌 것" 절), `// noinspection` 1건, 각종 어노테이션·로그 메시지는 컴파일·런타임·정적분석에 관여합니다. 그래서 **backend 전체 잔존 주석 검사의 기대값은 0이 아니라 `1`** 입니다.

**예외적으로 남아 있는 주석을 발견했다면**(이관에서 누락됐거나 규칙을 모르는 채 추가된 것) 그때는 **먼저 그 내용을 문서에 옮겨 적고, 그다음 주석을 지웁니다.** 순서를 뒤집으면 무엇을 옮겨야 했는지가 사라집니다. 이것은 신규 작성 규칙이 아니라 **잔존 주석을 정리할 때만 적용되는 절차**입니다.

분류 기준(A 가드 / B 아키텍처 / C 도메인 규칙 / D 미이관 삭제), 검사 명령과 zsh 인용 함정, 감수한 손실(`{@link}` 1,126건 소실)은 `backend/docs/conventions/code-style.md`의 "java 주석 금지 규칙" 절에 있습니다. `application*.yml`·`build.gradle`은 단위 라벨·블록 제목 같은 예외를 두므로 같은 파일의 "설정·빌드 스크립트 주석 규칙" 절을 따릅니다. **frontend는 이 규칙의 대상이 아닙니다.**

## 규칙 문서 개정 규칙

`CLAUDE.md`·`AGENTS.md`·`docs/domain` 같은 규칙 문서는 **현재 규칙만** 담습니다. 이력이 본문에 섞이면 현재 규칙을 찾는 비용이 이력 더미에 묻히기 때문입니다.

- **규칙을 바꾸면 본문을 현재 규칙으로 덮어씁니다.** 지운 줄 표시(취소선)나 "언제 무엇에서 바뀌었다"는 개정 이력 꼬리표를 남기지 않습니다.
- **결정 경위는 그 규칙을 소유한 문서의 `## 결정 경위` 절에 적습니다.** 소유 문서는 규칙이 사는 모듈의 `AGENTS.md`나 `docs/domain/{도메인}.md`이고, 여러 모듈에 걸친 backend 규칙은 `backend/AGENTS.md`, 문서 운영 규칙은 `docs/workflow/README.md`입니다. **한 결정은 한 문서에만 둡니다** — 다른 문서는 링크로 가리킵니다.
- **결정 기록용 별도 디렉터리·파일을 만들지 않습니다.** `docs/adr/` 같은 결정 전용 폴더나 "결정 1건 = 파일 1개" 형식은 쓰지 않습니다(`.claude/settings.json`의 PreToolUse 훅이 `docs/adr/` 쓰기를 막습니다). 결정이 소유 문서와 갈라져 두 벌이 되기 때문입니다.
- **`CLAUDE.md`에는 결정 경위를 두지 않습니다.** 세션마다 자동으로 읽히는 파일이라 이력이 쌓이면 매 세션의 컨텍스트를 잡아먹습니다. `CLAUDE.md` 규칙의 경위는 그 규칙의 상세판이 있는 `AGENTS.md`(없으면 `backend/AGENTS.md`·`docs/workflow/README.md`)에 둡니다.
- **다른 문서·테스트 메시지가 참조하는 제목은 유지합니다.** 앵커 링크·`"…" 절` 언급·ArchUnit `.because("...")` 문구가 깨지기 때문입니다.
- **본문의 결정 링크는 결정 경위가 꼭 필요한 곳에만 답니다.** 절마다 다는 것이 기본이 아닙니다.

**결함이나 설계를 고치면 공통 규칙으로 만들지 판단합니다** ([결정 0125](docs/workflow/README.md#decision-0125))

- 먼저 같은 문제가 다른 곳에도 있는지 검색합니다. 요청 범위 밖이면 고치지 말고 목록으로 보고합니다.
- 2곳 이상이거나 재발한 문제면 공통 규칙을 추가합니다. 기존 규칙으로 충분하면 추가하지 않습니다.
- 한 곳뿐이면 공통 규칙을 만들지 않습니다. 동작이 바뀌었으면 `docs/domain`이나 모듈 `AGENTS.md`에 적고, 돈·권한·개인정보 문제면 통합 테스트도 추가합니다.
- 공통 규칙을 오탐 없이 검사할 수 있으면 가드 테스트도 추가합니다.
- 완료 보고에 `규칙 판단: {불필요 | 문서 | 문서+가드} — {검색 결과와 이유}` 한 줄을 적습니다.

**`## 결정 경위` 절 작성 규칙**

- 이 절은 **항상 문서의 마지막 `##` 절**입니다. 없으면 문서 끝에 새로 만들고, 항목은 번호 순으로 둡니다.
- 번호는 **저장소 전체에서 하나로 이어지는 4자리 일련번호**입니다. 새 번호는 아래 명령의 출력 + 1입니다.

  ```bash
  git grep -ohE 'id="decision-[0-9]{4}"' -- '*.md' | sort | tail -1
  ```

- 항목 형식은 다음과 같습니다. 앵커는 `<a id="decision-NNNN">`로 고정해 제목을 고쳐도 링크가 깨지지 않게 합니다. 링크는 `[결정 NNNN](경로#decision-NNNN)`(같은 문서면 `#decision-NNNN`)으로 겁니다.

  ```markdown
  <a id="decision-NNNN"></a>

  ### NNNN. {결정 제목}

  - 상태: 채택 | 대체됨(→ [결정 MMMM](…#decision-MMMM))
  - 결정 커밋: `{해시 9자리}` ({YYYY-MM-DD})
  - 대체한 결정: [결정 KKKK](…#decision-KKKK) (없으면 —)

  #### 맥락
  #### 이전 규칙
  #### 결정
  #### 근거
  #### 결과·감수한 손실
  ```

- **`결정 커밋` 줄은 결정 항목을 담은 커밋이 main에 들어간 뒤 그 해시로 채웁니다.** 커밋하기 전에는 해시가 없으므로 줄 머리에 `- 결정 커밋: 미정`으로 두고, 커밋·push한 뒤 후속 커밋으로 9자리 해시를 기입합니다. 이미 `결정 PR` 링크로 적힌 항목은 그 PR의 squash 커밋을 가리키므로 그대로 둡니다.

- 결정이 앞선 결정을 덮으면 **새 번호의 항목을 추가**하고, 덮인 항목은 상태를 `대체됨(→ 새 번호)`으로 바꾼 뒤 **"결정" 절의 요약(before/after 표)만 남기고 나머지 절을 지웁니다.** 지운 원문은 git 이력에 남습니다.
- 잔존 이력 표기 검사는 리포 루트에서 실행하며 **기대값은 0줄**입니다. `## 결정 경위` 절은 이력을 담는 곳이라 검사에서 뺍니다. 패턴의 `[복]` 같은 문자 클래스는 이 명령 줄이 자기 자신에 걸리지 않게 하려는 것입니다.

  ```bash
  for f in CLAUDE.md $(git ls-files 'backend/*.md' 'docs/domain/*.md' 'docs/workflow/*.md'); do
    awk -v f="$f" '/^## /{skip=($0=="## 결정 경위")} !skip && /번[복]|~[~]|후 갱[신]\)|\(개[정]|개[정] —|당시 이[름]|당시 기[록]/{print f":"FNR": "$0}' "$f"
  done
  ```

## E2E 테스트 (MCP Playwright) — 검증 세션 전용

> **이 절은 브라우저 검증을 명시적으로 요청받은 세션에만 적용됩니다.** 구현 세션은 위 "AI 규칙"에 따라 브라우저 검증을 수행하지 않으므로 이 절을 실행 대상으로 삼지 않습니다.
>
> 또한 이 절이 다루는 것은 **MCP Playwright를 통한 AI의 화면 검증**입니다. `frontend/web/e2e/`에 있는 `@playwright/test` 스펙 파일 자산은 별개 트랙이며 각 앱의 `AGENTS.md`가 설명합니다.

브라우저 조작이 필요한 E2E 테스트/검증 작업은 `npx playwright test` 대신 **MCP Playwright 도구**(`mcp__playwright__*`)를 사용합니다. 로그인이 필요한 플로우는 아래 테스트 계정으로 로그인합니다.

- 테스트 계정 정보는 해당 앱 디렉터리 `.env.local`의 `E2E_USERNAME`, `E2E_PASSWORD`를 사용합니다.
- **로그인은 AI가 직접 합니다.** 이 계정은 로컬 DB 전용 테스트 계정이라 값이 대화에 보여도 되므로, `.env.local`에서 읽어 `browser_fill_form` 등으로 입력합니다. "값이 노출된다"는 이유로 사용자에게 브라우저 로그인을 요청하거나 로그인 단계를 건너뛰지 않습니다. 계정 값은 이슈 파일·문서 같은 산출물에는 옮겨 적지 않습니다.
- 해당 앱 디렉터리에서 기동한 개발 서버(`npm run dev`)가 실행 중이어야 합니다.
- Playwright MCP 서버는 **리포지토리 루트의 `.mcp.json`**(프로젝트 스코프)에 등록되어 있습니다. 개인 설정(`~/.claude.json`)에 의존하지 않으므로 클론 경로가 바뀌어도 유지됩니다.
- 세션에 `mcp__playwright__*` 도구가 보이지 않으면 서버가 연결되지 않은 상태입니다. 이때는 검증을 생략하지 말고 다음을 확인합니다.
  1. `claude mcp list`로 `playwright` 상태를 확인합니다.
  2. `⏸ Pending approval`이면 프로젝트 스코프 서버의 최초 신뢰 승인이 필요합니다. 대화형 `claude` 세션에서 승인한 뒤 세션을 재시작합니다.
  3. 그래도 연결되지 않으면 `npx -y @playwright/mcp@latest --version`으로 패키지 설치 가능 여부를 확인합니다.
  4. 위 조치로도 연결되지 않으면, 브라우저 검증을 수행하지 못했다는 사실과 원인을 작업 보고에 명시합니다.

### 검증→수정 자동 루프 (검증 세션 전용)

**검증을 요청받은 세션(`/task-verify`가 `api-verify.md` → `playwright.md` 순서로 한 세션에서 수행. 이 절은 그중 `playwright.md` 단계)의 기본 동작은 "검증 + 이슈 문서 작성 후 종료"입니다.** 이슈를 발견해도 이 세션은 코드를 고치지 않고 `playwright-issue-v{N}.md`만 쓴 뒤, 보고에 **다른 탭에서 붙여넣을 수정 명령**(`/task-autopilot docs/tasks/{slug}/playwright-issue-v{N}.md`)을 제시하고 멈춥니다. 아래 루프(수정 세션 자동 토스·재검증)는 사용자가 **`자동수정`을 명시한 경우에만** 돌립니다.

**기본 동작(자동수정 미지정)의 라운드 번호 `N`** 은 그 작업 폴더에 이미 있는 `playwright-issue-v*.md`의 최대 번호 + 1이고, 없으면 1입니다. 직전 라운드 파일이 있으면 대조해 **같은 이슈가 수정 후에도 재현되면 보고에 "근본 원인 의심"으로 명시**합니다. 이슈가 없으면 "이슈 없음"을 보고하고 이슈 파일을 만들지 않습니다.

**명령문은 `docs/workflow/README.md`에 있습니다.** 팀에 공유하는 사용법 문서이므로, 명령문을 바꿀 때는 그 파일을 고칩니다.

이 루프에서 **검증(브라우저 조작)은 이 세션이 직접 하고, 수정만 별도 프로세스로 토스합니다.** 수정을 분리하는 이유는 두 가지입니다 — 검증 세션의 컨텍스트에 구현 작업이 섞이지 않아야 다음 라운드 검증이 편향되지 않고, 수정은 autopilot의 QA·검증 파이프라인을 온전히 태울 수 있기 때문입니다.

**반대로 검증은 분리할 수 없습니다.** `claude -p` headless 세션에는 프로젝트 스코프 MCP 서버의 신뢰 승인이 적용되지 않아 `mcp__playwright__*` 도구가 아예 없습니다. 그래서 검증을 하위 프로세스로 토스하면 "도구가 없어 검증 못 함"으로 조용히 끝납니다. **브라우저 조작은 반드시 이 대화형 세션이 수행합니다.**

#### 루프 절차 (`자동수정` 지정 시에만)

라운드 `N`을 1부터 시작합니다.

1. **검증 수행** — `docs/tasks/{slug}/playwright.md`의 시나리오를 `mcp__playwright__*`로 실행합니다.
2. **이슈 없음 → 종료.** "라운드 N 검증 완료, 이슈 없음"을 채팅으로 보고하고 루프를 끝냅니다. 이슈 파일은 만들지 않습니다.
3. **이슈 있음 → `docs/tasks/{slug}/playwright-issue-v{N}.md` 작성** (위 항목 구성 규칙대로).
4. **직전 라운드와 대조** — `playwright-issue-v{N-1}.md`가 있으면 비교합니다. **같은 이슈가 수정 후에도 재현되면 근본 원인 문제이므로 루프를 즉시 중단**하고, 반복된 이슈와 두 라운드 파일 경로를 함께 보고합니다.
5. **라운드 한도 확인** — `N`이 **3을 초과하면 중단**하고 남은 이슈를 보고합니다. 무한 루프와 토큰 폭주 방지입니다.
6. **수정 세션 토스** — 아래 명령으로 headless 수정 세션을 띄우고 **완료까지 기다립니다**.

   ```bash
   claude -p "/oh-my-claudecode:autopilot docs/tasks/{slug}/playwright-issue-v${N}.md 에 기록된 이슈를 모두 수정해줘. 브라우저 검증은 하지 말고 코드 수정과 backend 빌드까지만 수행해줘." \
     --permission-mode acceptEdits \
     > /tmp/playwright-fix-v${N}.log 2>&1
   ```

   - 백그라운드(`&`)로 던져놓고 다음 단계로 넘어가지 않습니다. 수정이 끝나기 전에 재검증하면 이전 코드를 검증하게 됩니다.
   - 로그를 파일로 남겨, 수정 세션이 무엇을 했는지 다음 단계에서 확인할 수 있게 합니다.
   - 수정 세션이 실패하거나 아무 변경도 하지 않았으면 루프를 중단하고 `/tmp/playwright-fix-v${N}.log`와 함께 보고합니다.
7. **backend 재기동** — 수정에 backend 코드 변경이 포함됐으면 위 [`java -jar` 규칙](#backend는-java--jar로-실행합니다-bootrun-사용-금지)대로 **`내리기 → 빌드 → 다시 띄우기`** 순서로 재기동합니다. 이 단계를 건너뛰면 수정 전 jar가 그대로 떠 있어 **수정했는데도 같은 이슈가 재현되고**, 4번 규칙에 걸려 "근본 원인"으로 잘못 판정됩니다.
8. `N`을 1 올리고 **1번으로 돌아갑니다.**

#### 보고 형식

루프가 끝나면(이슈 없음·반복 이슈·라운드 한도 중 어느 쪽이든) 다음을 함께 보고합니다.

- 수행한 라운드 수와 종료 사유
- 생성한 `playwright-issue-v*.md` 파일 경로 전부
- 라운드별로 무엇이 수정됐는지 요약
- 남은 미해결 이슈(있으면)

#### 이 루프를 돌리지 않는 경우

- **`자동수정`이 명시되지 않은 모든 경우**(기본 동작) → 1~3번까지만 하고 이슈 파일 경로와 수정 명령을 보고한 뒤 멈춥니다. "검증만"·"수정하지 마"도 같은 결과입니다.
- MCP Playwright가 연결되지 않아 검증 자체를 못 한 경우 → 위 "Playwright MCP가 연결되지 않을 때" 절을 따릅니다. **이슈 파일을 만들지 않고, 수정 세션도 띄우지 않습니다.**

### API 검증→수정 자동 루프 (API 검증 세션 전용)

**`/task-verify`의 `api-verify.md` 단계도 [검증→수정 자동 루프](#검증수정-자동-루프-검증-세션-전용)와 같은 구조(기본은 이슈 문서 작성 후 종료, `자동수정` 지정 시에만 루프)로 진행합니다.** 다른 점만 적습니다.

| 항목 | Playwright 루프 | API 루프 |
|---|---|---|
| 검증 수단 | `mcp__playwright__*` | `curl` (jar 기동 후 호출) |
| 이슈 파일 | `playwright-issue-v{N}.md` | `api-issue-v{N}.md` (항목: 재현 curl / 기대 응답 / 실제 응답 / 관련 파일·API / 추정 원인 / 조치 상태) |
| 수정 세션 명령 | `claude -p "/oh-my-claudecode:autopilot docs/tasks/{slug}/playwright-issue-v${N}.md ..."` | 같은 형태, 대상만 `api-issue-v${N}.md`, 로그 `/tmp/api-fix-v${N}.log` |
| 빌드·재기동 | 수정에 backend 변경이 있을 때 | **매 라운드 시작 시** `내리기 → 빌드 → 다시 띄우기`(검증 대상이 jar 자체이므로) |
| 중단 조건 | 이슈 없음 / 같은 이슈 재현 / 3라운드 초과 | 동일 |

- **수정만 headless로 토스하고, 빌드·기동·curl은 대화형 세션이 합니다.** headless 세션은 `gradlew`가 승인 거부되므로 수정 세션에는 코드 수정만 맡깁니다.
- **쓰기 요청 전에 `backend/.env`의 `DB_URL`이 로컬 DB인지 확인합니다.** 로컬이 아니면 쓰기 시나리오를 실행하지 않고 보고합니다. 비밀번호·토큰 값은 출력·기록하지 않습니다.
- 스키마 변경(`*.sql`)이 미적용이면 [로컬 DB 스키마 반영](#로컬-db-스키마-반영-마이그레이션-도구-없음) 절에 따라 직접 적용한 뒤 진행합니다.
- 기본 동작에서는 이슈 파일(`api-issue-v{N}.md`) 작성까지만 하고 수정 명령(`/task-autopilot docs/tasks/{slug}/api-issue-v{N}.md`)을 보고합니다. 수정 뒤 재검증은 `/task-verify`를 다시 실행하며 라운드 번호는 기존 최대 번호 + 1입니다.
- **`/task-verify`는 API 단계를 먼저, UI 단계를 나중에 수행하며 backend jar는 한 번만 빌드·기동합니다.** API 단계에 이슈가 있으면 UI 단계는 보류합니다(인자 `UI도`로 강제 실행). 원인이 API인 이슈가 Playwright 이슈로 섞이는 것을 막기 위해서입니다. 이슈 파일은 `api-issue-v{N}.md`·`playwright-issue-v{N}.md`로 계속 분리합니다.

## 리포지토리 구조

```
backend/    Spring Boot Gradle 멀티모듈 (rootProject: tastyhouse-api)
frontend/   Next.js 앱 3개 — web(사용자 모바일 웹) · admin(관리자) · ceo(점주)
docs/       domain(도메인별 비즈니스 지식 문서) · workflow(명령·작업 흐름) · oauth · pg
```

- **backend 모듈** (`backend/settings.gradle`, include 39줄 + 암묵 `infrastructure` 컨테이너 = 40개)은 세 갈래와 테스트 전용 모듈 1개(`cross-app-integration-test` — 두 앱 jar를 프로세스로 띄워 교차 앱 경합을 검증, 프로젝트 의존 0)입니다.
  - **실행 앱 4개**(bootJar): `web-api`, `admin-api`, `ceo-api`, `batch-module` — 컨트롤러/스케줄러 트리거와 부트스트랩만 갖는 thin adapter입니다.
  - **application 계층 5개**: 코어 `application-core`(2개 앱 이상이 쓰는 도메인 서비스·도메인 이벤트 리스너·`@Configuration`·앱 전용 SPI 포트를 뺀 모든 `port.out` 계약) + 앱 모듈 `web-application`·`admin-application`·`ceo-application`·`batch-application`(그 앱 하나만 쓰는 UseCase·Command·서비스·앱 전용 SPI 포트). 어느 쪽도 infrastructure를 컴파일 클래스패스에 두지 않습니다. 자바 패키지는 5모듈 모두 `com.tastyhouse.application..` 하나를 나눠 씁니다(split package). **앱 소속은 Gradle 모듈이 표현합니다** — 다른 앱의 타입을 쓰면 컴파일 에러입니다. 규칙·근거는 `backend/docs/conventions/modules.md`의 "앱 모듈 경계 규칙" 절과 `backend/application-core/AGENTS.md`에 있습니다([결정 0036](backend/AGENTS.md#decision-0036)).
  - **공유 모듈**: `domain`, `security-core`, `security-module`, `logging-module`, `api-common-module`, 그리고 `infrastructure:*` 24개.

  `infrastructure`는 기술별로 나뉜 **중첩 프로젝트**입니다(디렉터리 `backend/infrastructure/{이름}/`, Gradle 좌표 `:infrastructure:{이름}`). 24개는 **driven 18 + 조립 6**입니다.

  | 구분 | 모듈 | 역할 |
  |---|---|---|
  | driven(아웃바운드 어댑터) 18 | `jpa` | JPA·QueryDSL 어댑터 전부 |
  | | `mysql` | MySQL 드라이버·HikariCP·datasource 설정(자바 코드 없음, DB 연결 코어) |
  | | `mybatis` | notice MyBatis 레거시 구현(쓰기+조회). web-api·admin-api가 의존하고 JPA 구현과 함께 등록되지만 `@Primary`가 JPA 쪽에 있어 주입되지 않습니다. 전환은 `@Primary`를 옮기고 재빌드 |
  | | `redis` | Redis 연결·rate limit 카운터·토큰 저장소 어댑터 |
  | | `restclient` | HTTP 코어 — Boot `RestClient.Builder` customizer만 둡니다(포트를 구현하지 않고, 예외·에러코드도 없음) |
  | | `firebase`·`aws-s3` | 파일 저장 벤더(`FileStoragePort` 구현) |
  | | `kakao-oauth`·`naver-oauth`·`apple-oauth`·`facebook-oauth` | 소셜 로그인 벤더 |
  | | `tosspayments` | 결제 PG 벤더 |
  | | `javamail`·`aws-ses` / `solapi`·`aws-sns` | 메일 벤더 / SMS 벤더 |
  | | `bbq`·`admdongkor` | 배치 수집(BBQ 메뉴·행정동 경계) |
  | 조립 6 | `persistence`·`file-storage`·`oauth`·`pg`·`mail`·`sms` | 자바 코드 없는 조립 스타터 — 구현 모듈을 `runtimeOnly`로 묶어 앱에 노출하는 것만 합니다. `persistence`=jpa + mysql(mybatis는 조립하지 않음), `file-storage`=firebase, `oauth`=소셜 벤더 4종, `pg`=tosspayments, `mail`=javamail, `sms`=solapi |

  **자바 패키지는 코드가 있는 17모듈 모두 `com.tastyhouse.infrastructure.{Gradle 모듈명의 하이픈을 점으로}` 하나를 루트로 씁니다**(`jpa`→`..infrastructure.jpa..`, `kakao-oauth`→`..infrastructure.kakao.oauth..`, `aws-s3`→`..infrastructure.aws.s3..`). 조립 스타터 6개와 `mysql`은 패키지가 없습니다. 각 모듈 아키텍처 테스트의 `shouldResideInModuleRootPackage`가 이 규칙을 강제합니다(`backend/docs/conventions/modules.md`의 "infrastructure 패키지 규칙" 절). 모듈 설정 클래스 `{Xxx}ModuleConfig`(필요한 모듈만)는 그 루트에 있고 스스로 스캔하지 않습니다 — 각 앱 부트스트랩의 중첩 `ModuleScanConfig`가 `com.tastyhouse.infrastructure`를 문자열로 스캔합니다(`backend/docs/conventions/modules.md`의 "모듈 등록 컨벤션" 절). 벤더의 외부 API wire DTO는 루트에 평면으로 두고 package-private으로 선언합니다 — 그 DTO를 쓰는 Client와 같은 패키지여야 하기 때문입니다(`backend/docs/conventions/code-style.md`의 "접근 제어자 규칙" 절).

  **앱별 사용**: 4앱 모두 `persistence`·`file-storage`를 의존하고, `redis`는 web·admin·ceo, `mybatis`는 web·admin, `oauth`·`mail`·`sms`는 web만, `pg`는 web·admin·batch, `bbq`·`admdongkor`는 batch만 직접 의존합니다. 벤더 구현(`firebase`·소셜 벤더 4종·`tosspayments`·`javamail`·`solapi`)은 앱이 아니라 조립 스타터가 의존합니다. `aws-s3`·`aws-ses`·`aws-sns`는 **어느 앱도 의존하지 않고 컴파일만 검증**합니다(provider 기본값이 전부 비-AWS — 전환 절차는 각 모듈 `AGENTS.md`). 웹 전용 포트를 구현하는 벤더(`javamail`·`solapi`·소셜 벤더 4종·`aws-ses`·`aws-sns`)는 `:web-application`을, `bbq`·`admdongkor`는 `:batch-application`을 의존합니다. 그 포트를 쓰는 서비스(`MailVerificationService`·`SmsVerificationService` 등)는 `web-application` 모듈의 `@Service`이므로 web에만 뜹니다. PG는 web(승인·취소)·admin(관리자 주문 취소)·batch(주기 대사)가 함께 쓰므로 포트·라우터(`PgPaymentGatewayRouter`)가 코어 `application-core`에 있고 `tosspayments`는 `:application-core`를 의존합니다([결정 0061](docs/domain/payment.md#decision-0061)).

  **에러코드는 그것을 던지는 가장 안쪽 모듈이 소유합니다**(`DomainErrorCode`·`ApplicationErrorCode`·`{Web,Admin,Ceo,Batch}ErrorCode`·`ApiErrorCode`). 외부 연동 실패 코드도 벤더 모듈이 아니라 그 실패를 번역하는 앱의 application 모듈이 소유합니다 — `SMS_SEND_*`·`MAIL_SEND_FAILED`·`SOCIAL_OAUTH_FAILED`는 `WebErrorCode`, `ADMIN_DONG_BOUNDARY_FETCH_FAILED`는 `BatchErrorCode`입니다. 벤더는 코드를 던지지 않고 실패를 담은 결과 record를 돌려주며, application 서비스가 `ApplicationException`으로 번역합니다. 규칙은 `backend/docs/conventions/errors.md`의 "예외·에러코드 소유 규칙" 절에, 모듈 지도와 배치 기준은 `backend/docs/conventions/modules.md`의 "모듈 지도" 절에 있습니다.
- **작업 전 해당 영역 문서를 먼저 읽습니다.** backend 각 모듈과 frontend 각 앱의 `src/` 하위 디렉터리에는 그 영역의 최신 상세 가이드가 담긴 `AGENTS.md`가 있으므로, 이 파일의 요약에 의존하지 말고 해당 문서를 직접 확인합니다.
- **도메인 로직 작업 전에는 `docs/domain/{도메인}.md`를 참조합니다.** 주문·쿠폰·포인트·등급 등 도메인별 비즈니스 규칙이 정리돼 있어, 코드만 읽고 추측하는 것보다 정확합니다.

## 개발 서버 포트

아래 경로는 리포지토리 루트 기준이며, 각 명령은 그 디렉터리에서 실행합니다. backend는 Gradle 멀티모듈이라 wrapper가 `backend/`에만 있으므로, 모듈 디렉터리가 아니라 `backend`에서 모듈 태스크를 실행합니다.

| 앱 | 실행 디렉터리 (리포 루트 기준) | 포트 |
|---|---|---|
| web (사용자) | `frontend/web` — `npm run dev` | 3000 (`next dev` 기본값) |
| admin (관리자) | `frontend/admin` — `npm run dev` | 3010 |
| ceo (점주) | `frontend/ceo` — `npm run dev` | 3020 |
| web-api | `backend` — `java -jar web-api/build/libs/web-api-0.0.1-SNAPSHOT.jar` | 8080 |
| admin-api | `backend` — `java -jar admin-api/build/libs/admin-api-0.0.1-SNAPSHOT.jar` | 8090 |
| ceo-api | `backend` — `java -jar ceo-api/build/libs/ceo-api-0.0.1-SNAPSHOT.jar` | 8100 |

**실행 단위는 위 표의 backend jar 4개뿐입니다** — 라이브러리 모듈은 각 fat jar 안에 들어갑니다(application 계층은 코어 `application-core-0.0.1-SNAPSHOT.jar` + 자기 앱의 `{앱}-application-0.0.1-SNAPSHOT.jar` 2개). 라이브러리 모듈을 나누거나 합쳐도 jar 이름·경로와 배포 스크립트는 바뀌지 않습니다.

backend는 실행 파일(jar)이 있어야 위 명령이 동작합니다. jar가 없으면(클론 직후·`clean` 후) `backend`에서 `./gradlew :{모듈}:build`로 먼저 만듭니다. **코드 변경 시마다 재빌드가 필요합니다** — 자세한 내용은 아래를 참조합니다.

### backend는 `java -jar`로 실행합니다 (`bootRun` 사용 금지)

**backend 앱은 로컬·운영 모두 `./gradlew build`로 만든 산출물을 `java -jar`로 실행합니다.** `bootRun`은 Gradle이 실행 환경을 대신 구성해 주므로 로컬에서만 통하는 경로·클래스패스 전제가 조용히 섞여 들어가고, 그 결과 "로컬에선 되는데 배포하면 안 되는" 차이가 생깁니다. 실행 방식을 하나로 통일하면 로컬에서 검증한 산출물이 곧 배포되는 산출물이 됩니다.

- **jar 이름의 버전은 `backend/build.gradle`의 `version`을 따릅니다**(현재 `0.0.1-SNAPSHOT`). 버전을 올리면 위 표의 파일명도 함께 바뀌므로, 명령을 복사하기 전에 `ls backend/{모듈}/build/libs/`로 실제 파일명을 확인합니다.
- **`-plain.jar`은 실행 대상이 아닙니다.** 같은 디렉터리에 `{모듈}-{버전}-plain.jar`(의존성 없는 클래스 묶음)이 함께 생성되는데, 이것을 실행하면 `no main manifest attribute` 오류가 납니다. 접미어 없는 쪽을 실행합니다.
- **백그라운드로 띄울 때는 로그를 파일로 남깁니다**(예: `nohup java -jar ... > /tmp/ceo-api.log 2>&1 &`). 기동 성공 판정은 포트 LISTEN 여부가 아니라 로그의 `Started {Xxx}ApiApplication` 마커로 합니다 — 포트는 부팅 도중에도 잠깐 열릴 수 있습니다.
- **코드 변경 시마다 `backend`에서 `./gradlew :{모듈}:build`로 재빌드합니다.** jar는 빌드 시점에 고정되므로 재빌드 없이 재실행하면 이전 코드가 그대로 뜨는데, 부팅은 성공하므로 변경이 반영되지 않은 것을 알아채기 어렵습니다.
- **재빌드 전에 그 모듈의 실행 중인 프로세스를 반드시 먼저 내립니다.** 앱이 떠 있는 상태로 빌드하면 Gradle이 jar를 삭제 후 재생성이 아니라 **같은 inode에 덮어쓰기**로 갱신하는데, JVM은 fat jar를 통째로 메모리에 올리지 않고 클래스가 필요한 시점에 파일 오프셋으로 lazy 로딩하므로 **아직 로드되지 않은 클래스의 오프셋이 전부 무효가 됩니다.** 순서는 `내리기 → 빌드 → 다시 띄우기`입니다.

  ```bash
  pgrep -lf 'ceo-api-.*\.jar'          # 1) 실행 중인지 확인
  pkill -f 'ceo-api-.*\.jar'           # 2) 떠 있으면 종료 (없으면 아무 일도 안 함)
  cd backend && ./gradlew :ceo-api:build   # 3) 빌드
  nohup java -jar ceo-api/build/libs/ceo-api-0.0.1-SNAPSHOT.jar > /tmp/ceo-api.log 2>&1 &  # 4) 재기동
  ```

  이 규칙을 어겨도 **그 순간에는 아무 일도 일어나지 않습니다.** 이미 로드된 클래스로 계속 동작하다가, 나중에 처음 필요해지는 클래스에서 `NoClassDefFoundError`가 터집니다. 증상과 원인의 시간 간격이 몇 시간까지 벌어지므로 아래 "간헐적으로 응답하지 않을 때" 절을 함께 참고합니다.
- **`build`는 테스트를 함께 실행하며, 테스트가 실패하면 jar가 만들어지지 않습니다.** 이 저장소에는 ArchUnit 레이어 규칙(`LayerRulesTest`)·`ErrorCatalogConventionTest`·`ErrorCatalogSnapshotTest`·`EmbeddedRecordComponentOrderTest` 등 규약 위반을 잡는 가드 테스트가 있으므로, 빌드 실패 시 테스트 출력을 먼저 확인합니다 — 대개 코드가 아니라 규약을 어긴 것입니다.
- **Testcontainers 통합 테스트는 `build`에 포함되지 않습니다.** `@Tag("integration")`이 붙은 테스트는 `test` 태스크에서 빠지고, `backend`에서 `./gradlew :infrastructure:jpa:integrationTest`(어댑터·락 수준)와 `:web-api:integrationTest`·`:admin-api:integrationTest`·`:ceo-api:integrationTest`(앱 컨텍스트 전체를 띄우는 HTTP → 서비스 → DB 수준)·`:batch-module:integrationTest`(batch 컨텍스트를 띄워 잡 UseCase → 서비스 → DB 수준)·`:cross-app-integration-test:integrationTest`(web·admin jar를 함께 띄워 HTTP로 교차 앱 경합 수준)로 따로 실행합니다(Docker 필요 — 없으면 이 태스크가 실패합니다). DB 잠금·동시성·결제·인가처럼 mock으로 검증할 수 없는 동작이 여기 있으므로, 그 영역을 고친 변경은 해당 통합 테스트를 통과해야 커밋됩니다. 대상 판정과 실행은 리포 루트의 `python3 backend/scripts/integration_guard.py run`이 하고(Docker 소켓 자동 감지), 통과 기록(스탬프)이 없는 결제·인가 경로 변경은 `.githooks/pre-commit`이 커밋을 거절합니다. 클론마다 한 번 `git config core.hooksPath .githooks`를 실행합니다. push하면 GitHub Actions가 전체를 다시 돌립니다. 상세는 `backend/infrastructure/jpa/AGENTS.md`의 비관적 락 항목과 각 앱 `AGENTS.md`의 "앱 수준 통합 테스트" 절.

#### 실행 디렉터리(CWD) 주의

**`java -jar`는 리포 루트와 `backend/` 두 곳에서만 실행합니다.** backend 설정은 `.env`를 `optional:file:.env` / `optional:file:backend/.env` **상대경로 두 벌**로 선언해(각 앱 `application.yml`) 이 두 위치를 지원하는데, 상대경로는 JVM 작업 디렉터리 기준으로 해석되므로 **그 밖의 디렉터리에서 실행하면 `.env`가 로드되지 않습니다.** 이때 DB 접속 정보 같은 필수 환경변수가 비어 부팅이 실패하거나, 더 나쁘게는 기본값으로 엉뚱한 대상에 붙습니다.

```bash
# 권장 — backend 디렉터리에서
cd backend && java -jar ceo-api/build/libs/ceo-api-0.0.1-SNAPSHOT.jar

# 가능 — 리포 루트에서 (backend/.env 경로 선언 덕분)
java -jar backend/ceo-api/build/libs/ceo-api-0.0.1-SNAPSHOT.jar

# 금지 — 그 외 디렉터리 (.env 미로드)
cd /tmp && java -jar ~/.../ceo-api-0.0.1-SNAPSHOT.jar
```

운영 배포처럼 CWD를 보장할 수 없는 환경에서는 `.env` 상대경로에 기대지 말고 환경변수를 직접 주입합니다(자격증명 파일은 `SECRETS_DIR`로 주입 — `backend/docs/conventions/modules.md`의 "시크릿 파일 로딩 규칙(configtree)" 참조).

#### backend가 간헐적으로 응답하지 않을 때 (진단 순서)

요청이 30초 타임아웃되는데 **어떤 요청은 정상 200으로 응답**한다면, 톰캣이나 네트워크를 의심하기 전에 **실행 중 재빌드부터 확인합니다.** 이 저장소에서 실제로 겪은 사고이고, 증상이 원인과 몇 시간 떨어져 있어 추적이 오래 걸립니다.

**1단계 — 기동 시각과 jar 수정 시각을 비교합니다.** 이 한 번으로 판별이 끝납니다.

```bash
grep 'Started .*ApiApplication' /tmp/ceo-api.log   # 프로세스가 뜬 시각
ls -la backend/ceo-api/build/libs/                 # jar가 만들어진 시각
```

**jar mtime이 기동 시각보다 나중이면 확정입니다** — 실행 중에 덮어쓴 것이므로 위 재빌드 규칙대로 `내리기 → 빌드 → 다시 띄우기`로 해소합니다. `lsof -p {PID} | grep '\.jar'`에 `deleted` 표시가 **없는데도** 파일이 바뀐 것이 덮어쓰기의 근거입니다.

**2단계 — 로그에서 아래 두 신호를 확인합니다.**

- `Exception in thread "http-nio-{포트}-exec-N"` — 워커 스레드가 catch되지 않은 예외로 **죽은** 것입니다. 요청마다 하나씩 사망해 스레드 풀이 고갈되고, 그 뒤 새 커넥션은 accept 큐에 쌓인 채 처리되지 않아 타임아웃이 납니다. 아직 살아있는 스레드가 잡은 요청만 200으로 응답하므로 **"간헐적"으로 보입니다.**
- `NoClassDefFoundError` / `ClassNotFoundException` — 특히 `ch.qos.logback.classic.spi.ThrowableProxy`처럼 **예외 로깅 시점에 처음 로드되는 클래스**에서 납니다. 이 예외 자체가 원인이지 부수 현상이 아닙니다.

**3단계 — 앱 로그에 `[REQUEST]` 라인이 있는지 봅니다.** 프론트는 요청을 보냈는데 backend 로그에 해당 `[REQUEST]`가 **아예 없다면**, 요청이 소켓까지는 도착했지만 처리할 스레드가 없어 서블릿 필터(`ApiLoggingFilter`)까지 도달하지 못한 것입니다. 이것도 위 스레드 고갈의 증거이며, **네트워크 문제로 오인하기 쉬운 지점**입니다.

부팅 자체가 실패한다면 다른 문제이므로 아래 DB 스키마 절을 확인합니다.

### 로컬 DB 스키마 반영 (마이그레이션 도구 없음)

**이 저장소에는 Flyway·Liquibase 같은 마이그레이션 도구가 없습니다.** 최종 상태는 `backend/schema.sql`에, 기존 DB를 그 상태로 옮기는 SQL은 `backend/migrations/`에 있습니다. 둘 다 파일일 뿐이라 스키마를 바꾸는 기능을 구현해도 **로컬 DB에는 저절로 반영되지 않습니다.** 접속 정보는 `backend/.env`에 있습니다. 앱 계정(`DB_USERNAME`·`DB_PASSWORD`)에는 `ALTER` 권한이 없으므로 스키마 변경에는 `DB_ADMIN_USERNAME`·`DB_ADMIN_PASSWORD`를 씁니다.

`application-jpa.yml`(`infrastructure:jpa` 소유 — `infrastructure:persistence`의 `application-persistence.yml`이 import한다)이 `ddl-auto: validate`라서, 엔티티와 실제 테이블이 어긋나면 부팅이 다음과 같이 **정상적으로 거부됩니다**.

```
Schema-validation: missing column [boundary] in table [ADMIN_DONG]
→ Unable to build Hibernate SessionFactory → APPLICATION FAILED TO START
```

- **스키마 변경이 포함된 기능을 구현했거나, 남의 브랜치를 받아 backend 부팅이 실패하면 이 드리프트를 먼저 의심합니다.**
- **에러에 찍힌 컬럼 하나만 고치지 말고 전수 대조합니다.** 하나를 추가하면 다음 컬럼에서 또 실패하므로, `schema.sql`의 `CREATE TABLE` 블록을 `information_schema.columns`와 통째로 비교해 누락 테이블·컬럼을 한 번에 뽑는 편이 빠릅니다.
- **DDL과 운영에도 필요한 데이터 보정 SQL은 `backend/migrations/{순번}-{slug}.sql`로 커밋합니다.** 플랜 세션은 초안을 `docs/tasks/{slug}/*.sql`에 쓰고, 구현 세션이 그 초안을 `backend/migrations/`로 옮겨 코드·`schema.sql`과 같은 커밋에 담습니다. 이름·머리말·적용 규칙은 `backend/migrations/README.md`에 있습니다.
- **로컬 DB에는 AI가 직접 적용합니다.** 구현 세션은 빌드가 통과한 뒤 적용하고, 검증 세션은 미적용이면 적용합니다. 사용자에게 실행을 부탁하거나 비밀번호를 묻지 않습니다. 플랜 세션은 작성만 합니다. 경위는 [결정 0135](docs/workflow/README.md#decision-0135)에 있습니다.
  - 적용 전에 `DB_URL`의 호스트가 `localhost`·`127.0.0.1`인지 확인합니다. 로컬이 아니면 실행하지 않고 보고합니다.
  - `information_schema`로 이미 적용된 변경인지 먼저 확인하고, 적용 뒤에도 같은 방법으로 결과를 확인해 보고합니다.
  - **기존 데이터를 잃는 작업은 실행 전에 선택지로 확인합니다**(`DROP TABLE`·`DROP COLUMN`·`TRUNCATE`, 기존 행의 `DELETE`·`UPDATE`, 값이 잘리는 타입 축소). 파일에 그런 문장이 섞여 있으면 통째로 실행하지 않고 조회 단계부터 나눠 실행합니다.
  - 비밀번호 값은 커밋되는 문서·산출물에 적지 않습니다. 저장소가 공개이기 때문입니다.

  ```bash
  # 리포 루트에서 실행. DB 이름은 DB_URL의 것을 씁니다.
  MYSQL_PWD="$(grep '^DB_ADMIN_PASSWORD=' backend/.env | cut -d= -f2-)" \
    mysql -h 127.0.0.1 -u "$(grep '^DB_ADMIN_USERNAME=' backend/.env | cut -d= -f2-)" \
    --default-character-set=utf8mb4 {DB 이름} < backend/migrations/{파일}.sql
  ```
- 컬럼을 추가해 부팅이 되더라도 **시드 데이터가 없으면 기능은 빈 상태로 동작합니다.** 좌표·경계처럼 NULL 허용 컬럼은 부팅을 막지 않으므로, 기능 검증까지 하려면 시드가 별도로 필요한지 확인합니다.
