---
description: docs/tasks 의 playwright.md 시나리오를 MCP Playwright 로 검증하고 이슈는 playwright-issue-v{N}.md 로 남긴다(수정은 다른 세션, '자동수정' 지정 시에만 루프)
---

`docs/tasks`의 `playwright.md` 하나를 기준으로 frontend 화면을 검증해줘. 검증은 **이 대화형 세션이 `mcp__playwright__*`로 직접** 하고, **기본 동작은 이슈 문서 작성 후 종료**야. 수정은 사람이 다른 탭에서 `/task-autopilot`으로 시작해. 규칙의 원문은 루트 `CLAUDE.md`의 "E2E 테스트 (MCP Playwright)"와 "검증→수정 자동 루프" 절이 소유하니, 여기 없는 세부는 그 절을 따라.

## 인자 해석
- 인자 없음 → `docs/tasks/playwright.md`
- `{덩어리-slug}` → `docs/tasks/{덩어리-slug}/playwright.md`
- `docs/`로 시작하거나 `.md`로 끝나는 값은 경로로 그대로 사용해.
- `E1, E5` 처럼 시나리오 번호가 들어 있으면 그 시나리오만 실행해.
- `자동수정`이 들어 있을 때만 아래 "자동수정 루프"를 돌려. 없으면(기본) 라운드 1회만 수행해. `검증만`·`수정하지 마`는 기본 동작과 같아.
- 파일이 없으면 검증을 시작하지 말고, `docs/tasks` 아래에서 찾은 `playwright.md` 후보를 AskUserQuestion 선택지 체크리스트로 보여주고 끝내.

## 사전 확인
1. `mcp__playwright__*` 도구가 보이는지 확인해. 안 보이면 이슈 파일을 만들지 말고 `claude mcp list`로 `playwright` 상태를 확인해 원인(`Pending approval` 등)을 보고하고 끝내.
2. `playwright.md`의 "사전 조건"을 읽어 필요한 개발 서버(web 3000 / admin 3010 / ceo 3020)와 backend(web-api 8080 / admin-api 8090 / ceo-api 8100), 계정, 테스트 데이터를 파악해. 계정은 해당 앱 `.env.local`의 `E2E_USERNAME`·`E2E_PASSWORD`를 쓰고 값은 출력하지 마.
3. 스키마 변경(`*.sql`)이 있으면 직접 실행하지 마. 미적용이면 사람이 적용해야 한다고 보고하고 멈춰.
4. backend가 필요하면 실행 중인 jar가 최신인지 확인해(`Started` 로그 시각 vs jar mtime, 마지막 소스 변경). 오래됐거나 없으면 `내리기 → ./gradlew :{모듈}:build → nohup java -jar` 순서로 띄우고 `Started {Xxx}ApiApplication` 마커로 기동을 확인해. 개발 서버는 각 앱 디렉터리에서 `npm run dev`로 띄워(`npm run build`는 하지 마).

## 라운드 절차
**N**은 해당 위치에 이미 있는 `playwright-issue-v*.md`의 최대 번호 + 1이고, 없으면 1이야.
1. `playwright.md`의 시나리오를 `mcp__playwright__*`로 실행하고 정상 플로우·예외 케이스를 기대 결과와 대조해.
2. **이슈 없음 → 종료.** "라운드 N 검증 완료, 이슈 없음"을 보고하고 이슈 파일은 만들지 마. 내가 띄운 프로세스는 내가 종료해.
3. **이슈 있음 → `docs/tasks/playwright-issue-v{N}.md` 작성.** 이전 라운드 파일은 지우지 마. 건별 섹션에 **재현 절차 / 기대 동작 / 실제 동작 / 관련 파일·API / 추정 원인 / 조치 상태**를 담아.
4. **직전 라운드와 대조** — `playwright-issue-v{N-1}.md`와 같은 이슈가 재현되면 두 파일 경로와 함께 "근본 원인 의심"으로 보고해(`자동수정`이면 루프도 중단).
5. **기본 동작은 여기서 종료.** 보고에 다른 탭에서 붙여넣을 수정 명령 `/task-autopilot docs/tasks/playwright-issue-v{N}.md`와, 수정 뒤 재검증은 `/task-verify-ui`를 다시 실행하라는 안내를 적어. 아래 6~8은 `자동수정`일 때만 해.
6. **한도 확인** — `N`이 3을 초과하면 중단하고 남은 이슈를 보고해.
7. **수정 토스** — 끝날 때까지 기다려. 백그라운드로 넘기지 마.

   ```bash
   claude -p "/oh-my-claudecode:autopilot docs/tasks/playwright-issue-v${N}.md 에 기록된 이슈를 모두 수정해줘. 브라우저 검증은 하지 말고 코드 수정과 backend 빌드까지만 수행해줘." \
     --permission-mode acceptEdits \
     > /tmp/playwright-fix-v${N}.log 2>&1
   ```

   수정 세션이 실패했거나 변경이 없으면 중단하고 `/tmp/playwright-fix-v${N}.log`와 함께 보고해. 수정에 backend 변경이 있었다면 사전 확인 4번대로 `내리기 → 빌드 → 띄우기`를 이 세션이 직접 한다(headless는 `gradlew`가 승인 거부됨).
8. `N`을 1 올리고 1번으로 돌아가.

## 지킬 규칙
- 기본 동작에서는 수정 세션을 띄우지 않고, 소스도 고치지 마.
- 커밋은 하지 말고, 수정 세션이 코드를 바꿨다면 끝나면 추천 커밋 메시지를 제시해.
- 실행 중인 jar를 덮어쓰며 빌드하지 마(항상 `내리기 → 빌드 → 띄우기`).
- 응답은 한국어로 작성해.

## 보고 형식
수행한 라운드 수와 종료 사유 / 다른 탭에서 붙여넣을 수정 명령(이슈가 있을 때) / 생성한 `playwright-issue-v*.md` 경로 전부 / 라운드별 수정 요약(자동수정일 때) / 남은 미해결 이슈 / 시나리오별 결과 표(번호 | 조작 | 기대 | 실제 | 판정).

## 추가 지시
$ARGUMENTS
