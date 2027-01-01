# 테스트·CI·배포·운영·워크플로 개선점 분석 (2027-01-01)

개선점 12건입니다. 가장 큰 세 가지는 frontend에 자동 검사가 없다는 것(O1), 스키마 변경 절차가 커밋되지 않는다는 것(O2), 배포·운영 설정이 저장소에 없다는 것(O3)입니다.

- 파일 수정, 빌드, 서버 기동, 네트워크 요청(`gh` 포함)은 하지 않았습니다.
- 수치는 적힌 명령으로 실제로 센 값입니다.
- 확신도 표기는 [README.md](README.md)의 "분석 조건"을 따릅니다. 이 문서의 항목은 O4의 graceful 설정 부재(재확인)를 빼면 모두 "확인"입니다.

## O1. frontend 3개 앱에 작동하는 자동 검사가 하나도 없음

- **확신도**: 확인. 호스팅 서비스 쪽에 빌드 검사가 따로 있는지는 저장소로 알 수 없습니다(`.vercel`, `vercel.json` 없음).
- **근거**
  - `.github/workflows/`에는 `backend-integration.yml` 하나뿐이고 `paths`가 `backend/**`입니다.
  - `frontend/web/.github/workflows/e2e.yml`이 추적되지만 GitHub은 리포 루트의 `.github`만 읽으므로 실행되지 않습니다. 파일 안에서도 push 트리거가 주석 처리돼 있습니다.
  - `frontend/{admin,ceo}/.husky/pre-commit`(lint-staged + biome)은 동작하지 않습니다. `core.hooksPath`가 `.githooks`이고, husky는 실행 위치에 `.git`이 없으면 종료합니다.
  - 테스트 파일 수(`git ls-files {app} | grep -E '\.(test|spec)\.(ts|tsx|js)$' | wc -l`): web 5(전부 `e2e/tests/`), admin 0, ceo 0. 소스(ts/tsx)는 web 979, admin 589, ceo 341입니다.
  - 세 앱 모두 `package.json`에 vitest·jest·testing-library가 없습니다. admin·ceo는 `playwright.config.ts`가 `testDir: "./e2e"`를 가리키는데 그 디렉터리가 없습니다.
  - admin·ceo에는 `type-check` 스크립트가 없습니다(web에만 `tsc --noEmit`).
- **왜 문제인가**: 루트 `CLAUDE.md`가 구현 세션의 `npm run build`를 금지하므로, 타입 에러와 깨진 import를 잡는 자동 관문이 없습니다. 발견은 별도 검증 세션의 수동 Playwright에 의존합니다.
- **개선 방향** (비용: 작음~중간)
  - 루트에 `frontend-check.yml`을 추가해 앱별 `npm ci` → lint → `tsc --noEmit` → `next build`를 돌립니다.
  - admin·ceo에 `type-check` 스크립트를 추가합니다.
  - 죽은 `frontend/web/.github`와 `.husky`는 지우거나 `.githooks/pre-commit`에서 호출하도록 합칩니다.
  - 단위 테스트 러너 도입은 그다음 단계입니다.

## O2. 스키마 변경 절차서가 gitignore 대상이라 적용 이력이 남지 않음

- **확신도**: 구조는 확인. 운영 DB에 실제 누락이 있는지는 확인하지 못했습니다.
- **근거**
  - `.gitignore`에 `docs/tasks/*`가 있습니다. `git ls-files '*.sql'` 결과는 `backend/schema.sql` 1개입니다.
  - `find docs/tasks -name '*.sql'`로 미추적 SQL 7개가 나옵니다(`member-default-address-unique`, `discount-price-floor`, `shop-phone-number`, `product-base-price`, `order-price-fallback`, `shop-rating`, `shop-primary-phone-unique`).
  - 표본 `docs/tasks/member-default-address-unique/schema.sql` 머리말에 "1단계(구현 전) → 2단계(새 코드로 빌드한 web-api를 띄운 뒤)", "2단계를 먼저 하면 … 항상 500"이라는 배포 순서 의존 절차가 적혀 있습니다.
  - `schema.sql`은 2,047줄, `CREATE TABLE` 126개, `ALTER`/`DROP` 0건입니다.
  - `schema.sql` 변경 커밋은 전체 31건, 2026-10-01 이후 13건입니다.
  - 어느 DB에 어디까지 적용됐는지 기록하는 테이블이나 파일이 없습니다.
- **왜 문제인가**: 새 작업 플랜이 `docs/tasks`를 덮어쓰면 절차서가 사라집니다. 운영·스테이징·다른 개발자 DB에 같은 순서로 재현할 수단이 없고, `ddl-auto: validate`는 컬럼 존재만 확인하므로 UNIQUE·인덱스·백필 누락은 부팅으로 드러나지 않습니다.
- **개선 방향**
  - 최소안(작음): 적용된 SQL을 `backend/migrations/{날짜}-{slug}.sql`로 커밋합니다.
  - 정식안(중간): Flyway를 도입하고 현재 `schema.sql`을 `V1__baseline.sql`로, 기존 DB는 `baselineOnMigrate`로 처리합니다.
- **Flyway 도입 시 걸림돌**
  - 6개 모듈의 `build.gradle`과 테스트 java 15개가 `tastyhouse.schema` 시스템 프로퍼티로 `schema.sql`을 Testcontainers에 주입합니다.
  - `integration_guard.py`의 `PREREQUISITE_PATHS`가 `backend/schema.sql`을 가리킵니다.
  - `schema.sql`이 md 16개 파일에서 57번 언급됩니다.
  - "DDL은 AI가 실행하지 않는다"는 규칙과 Flyway의 부팅 시 자동 적용이 충돌하므로, 운영은 `validate`만 하고 적용은 사람이 하는 방식으로 정해야 합니다.

## O3. 배포·실행 환경 정의가 저장소에 없음

- **확신도**: 저장소에 없음은 확인. 저장소 밖(서버의 수동 스크립트 등)에 있는지는 확인하지 못했습니다.
- **근거**
  - `git ls-files | grep -iE 'dockerfile|compose|\.tf$|\.sh$|Makefile|Procfile|appspec|Jenkinsfile|vercel\.json'` 결과가 0건입니다.
  - 워크플로는 테스트만 하고 jar 업로드나 배포 단계가 없습니다.
  - Spring 프로파일을 쓰지 않습니다. main resources의 yml 29개에 `on-profile`이 없고 환경 차이는 전부 환경변수입니다.
  - yml이 참조하는 환경변수는 60종이고 그중 기본값 없는 필수값이 33종입니다.
  - backend에는 `.env.example`이 없습니다(frontend 3앱에는 있음).
  - 로컬 MySQL·Redis를 띄우는 compose 파일도 없습니다.
- **왜 문제인가**: 배포와 롤백이 사람의 기억에 의존합니다. 신규 참여자는 33개 필수 키를 yml과 AGENTS.md를 뒤져 찾아야 합니다.
- **개선 방향** (비용: 중간)
  - `backend/.env.example`(키 이름만)을 추가합니다.
  - 로컬 의존성용 `docker-compose.yml`(MySQL 8 + Redis)을 추가합니다.
  - 앱 4개가 공유하는 Dockerfile 1개 또는 jar를 만드는 release 워크플로를 둡니다.
  - 배포·롤백 절차를 `docs/workflow`에 적습니다.

## O4. 운영 관측 수단이 콘솔 로그뿐이고 graceful shutdown이 없음

- **확신도**: 확인 (graceful 설정 부재는 재확인)
- **근거**
  - `git grep -nE 'actuator|management:|shutdown|lifecycle|micrometer|prometheus|sentry|zipkin|datadog' -- '*.gradle' '*.yml' '*.xml'` 결과는 버전 오버라이드 1줄뿐입니다. actuator 의존성, `/health` 엔드포인트, `server.shutdown: graceful`이 모두 없습니다.
  - logback 설정 파일이 없고 `backend/logging-module/src/main/resources/application-logging.yml`의 콘솔 패턴(색상 코드 포함 텍스트)만 있습니다. JSON 인코더는 없습니다.
  - 요청 id는 `ApiLoggingFilter`가 요청마다 새로 만들어 MDC에 넣습니다. 들어오는 `X-Request-Id`를 이어받지 않고, frontend `src`에도 해당 헤더 사용이 0건입니다.
  - `datasource.hikari`의 `socketTimeout` 기본값이 0(무제한)입니다(`application-mysql.yml`).
- **왜 문제인가**: 로드밸런서나 배포 스크립트가 쓸 준비 상태 신호가 없어 "로그의 `Started` 문자열 grep"이 유일한 판정 수단입니다. 재배포 때 처리 중이던 결제 요청이 즉시 끊깁니다([backend.md](backend.md)의 B4). `CLAUDE.md`에 기록된 "톰캣 스레드 고갈" 사고는 스레드·커넥션 메트릭이 있었다면 바로 보였을 유형입니다.
- **개선 방향** (비용: 작음~중간)
  - `spring-boot-starter-actuator`를 넣고 health(liveness/readiness)만 노출합니다.
  - `server.shutdown: graceful`과 `spring.lifecycle.timeout-per-shutdown-phase`를 설정합니다.
  - 운영용 JSON 콘솔 로그로 전환하고 수신한 `X-Request-Id`를 이어받습니다.
  - ERROR 로그는 Discord 웹훅 appender나 Sentry로 보냅니다.

## O5. 배치 실패를 알아챌 수단이 ERROR 로그 한 줄뿐

- **확신도**: 코드 구조는 확인. 운영에서 외부 로그 수집·알림이 붙어 있는지는 확인하지 못했습니다.
- **근거**
  - `backend/batch-module/src/main`의 스케줄러 클래스 12개(`@Scheduled` 13개)가 `try { … } catch (Exception e) { log.error(...) }`로 예외를 삼킵니다(표본: `PaymentReconcileScheduler`, `RankScheduler`).
  - 시작·완료 로그가 `PaymentReconcileScheduler`에서는 `log.debug`인데 root 레벨이 INFO라 찍히지 않습니다.
  - `schema.sql`에 잡 실행 이력 테이블이나 락 테이블이 없습니다.
  - batch는 `web-application-type: none`이라 헬스 엔드포인트도 없습니다.
  - 스케줄러 스레드는 기본값 1개입니다([backend.md](backend.md)의 B9).
- **왜 문제인가**: 결제 대사, 정산 재시도, 방치 주문 취소가 10분 주기 배치인데, 프로세스가 죽거나 앞 잡에 막혀도 "로그가 조용한 것"과 구분되지 않습니다. `PG_RECONCILE_MANUAL_REQUIRED` ERROR가 수동 개입 신호라고 문서에 적혀 있지만 그 로그를 사람에게 전달하는 경로가 없습니다. 인스턴스를 2개 띄우면 중복 실행을 막을 락도 없습니다.
- **개선 방향** (비용: 작음~중간)
  - 잡 실행 이력(잡명·시작·종료·결과·처리 건수)을 테이블이나 INFO 로그로 남깁니다.
  - 실패와 `*_MANUAL_REQUIRED`는 Discord로 알립니다(CI용 웹훅 패턴 재사용).
  - 마지막 성공 시각을 기준으로 한 무응답 감지를 둡니다.
  - 다중 인스턴스 계획이 있으면 ShedLock을 넣습니다.

## O6. main 직접 push + 사후 CI 구조의 구멍

- **확신도**: 구조는 확인. 실제 CI 실패 빈도와 실행 시간은 확인하지 못했습니다.
- **근거**
  - `.githooks/pre-commit`은 `integration_guard.py check`만 실행합니다. 컴파일, 단위 테스트, ArchUnit은 커밋 관문이 아닙니다.
  - `integration_guard.py`의 `PACKAGE_KEYWORD`가 order·payment·coupon·point·reservation·auth·security·product 등만 대상으로 삼으므로 member·shop·review 등의 변경은 로컬 검사 없이 push됩니다.
  - 훅은 클론마다 `git config core.hooksPath .githooks`를 수동 설정해야 켜집니다.
  - CI는 main에서 곧바로 이어지는 배포 단계가 없어 "CI 통과한 커밋만 배포"를 강제하지 못합니다.
  - 2026-12-18 이후 backend를 건드린 커밋 59개 중 12개는 `backend/**/*.md`만 바꿨는데도 전체 빌드와 통합 테스트 6종을 유발합니다.
- **왜 문제인가**: 같은 작업 트리를 여러 세션이 동시에 쓰고 커밋이 잦아(12월 135커밋), 실패한 커밋 위에 다음 커밋이 쌓이면 원인을 가려내기 어렵습니다.
- **개선 방향** (비용: 작음)
  - 워크플로에 md만 바뀐 경우를 건너뛰는 조건을 추가합니다.
  - pre-push 훅에서 `./gradlew build -x test`나 변경 모듈 테스트를 돌립니다.
  - 배포 파이프라인을 만들 때 "마지막 green 커밋"만 대상으로 삼습니다.
  - 훅 설정을 setup 스크립트로 자동화합니다.

## O7. Spring Boot 3.2.4 고정과 수동 CVE 패치, 의존성 갱신 자동화 없음

- **확신도**: 버전과 자동화 부재는 확인. "3.2.x OSS 지원 종료"와 "jackson 2.21이 Boot 3.2 검증 범위 밖"은 추정입니다.
- **근거**
  - `backend/build.gradle`: Spring Boot `3.2.4`, dependency-management `1.1.4`.
  - Gradle `8.7`. Java 21은 `sourceCompatibility`로만 지정하고 toolchain은 없습니다.
  - BOM을 덮어쓰는 `ext[...]`가 7개 있습니다(netty 4.1.137, jackson-bom 2.21.7, httpclient5, httpcore5, commons-lang3, opentelemetry, testcontainers).
  - `.github/dependabot.yml`, `renovate.json`, OWASP dependency-check 플러그인이 없습니다.
  - 버전 카탈로그가 없고 `archunit-junit5:1.2.1`이 31개 `build.gradle`에 문자열로 반복됩니다.
  - frontend는 Node 버전 고정(`.nvmrc`, `engines`)이 없습니다.
- **왜 문제인가**: BOM이 관리하는 라이브러리 7개를 덮어쓰면 Spring Boot가 검증한 조합에서 벗어나고, 새 CVE가 나올 때마다 사람이 찾아 올려야 합니다.
- **개선 방향**
  - Dependabot이나 Renovate 설정 파일 추가(작음)
  - `gradle/libs.versions.toml`로 버전 일원화(작음~중간)
  - Spring Boot 3.5 계열 업그레이드(중간). 오버라이드 대부분이 사라집니다.
  - Gradle wrapper 갱신(작음)

## O8. application 서비스·컨트롤러의 단위 테스트 밀도가 낮고 통합 테스트는 일부 도메인에 집중됨

- **확신도**: 수치는 확인. 파일명 기준이라 다른 이름의 테스트가 같은 서비스를 덮을 수 있습니다. 서비스 다수가 단순 위임이라는 점([backend.md](backend.md)의 B12)도 감안해야 합니다.
- **근거** (`find {모듈}/src/main -name '*Service.java'` 대 `find {모듈}/src/test -name '*ServiceTest.java'`)

| 모듈 | 서비스 | 서비스 테스트 |
|---|---|---|
| web-application | 202 | 17 |
| admin-application | 214 | 9 |
| ceo-application | 215 | 22 |
| application-core | 34 | 25 |
| batch-application | 17 | 11 |

  - 컨트롤러는 web-api 44, admin-api 48, ceo-api 55개인데 `*ControllerTest.java`는 0개입니다.
  - `security-core`는 main 10개에 테스트 0개입니다.
  - 통합 테스트(`*IntegrationTest.java`)는 web-api 27, admin-api 16, ceo-api 42, batch-module 7, infrastructure/jpa 14, cross-app 1입니다.
  - 통합 테스트가 없는 도메인: banner·event·faq·notice·notification·partnership·rank·region·search·file·holiday·menureview
  - 로그인·토큰 재발급 경로를 언급하는 통합 테스트는 `AdminApiAuthzIntegrationTest` 1개뿐입니다. web·ceo 쪽은 0건입니다.
  - 커버리지 도구(jacoco)가 없습니다.
  - 전체 규모는 테스트 클래스 559개, `@Test`류 3,191개, ArchUnit 사용 파일 40개입니다.
- **왜 문제인가**: 요청 바인딩, 검증 어노테이션, 응답 직렬화, 에러코드 매핑 같은 컨트롤러 계층의 계약을 검증하는 것은 일부 통합 테스트뿐입니다. 어디가 비었는지 수치로 볼 수단도 없습니다.
- **개선 방향** (비용: 중간)
  - jacoco 리포트만 먼저 붙여 빈 곳을 수치로 확인합니다(작음).
  - web·ceo 로그인/리프레시 통합 테스트를 추가합니다.
  - 앱별 컨트롤러 슬라이스 테스트(검증 실패 400, 에러 래퍼)를 대표 엔드포인트부터 추가합니다.

## O9. 규칙 문서가 커서 세션마다 읽기 비용이 크고, 결정 해시 기입 커밋이 이력을 채움

- **확신도**: 수치는 확인. 토큰 환산량과 실제 세션 영향은 추정입니다.
- **근거** (`wc -lc`)

| 파일 | 줄 | 바이트 |
|---|---|---|
| `CLAUDE.md` (매 세션 자동 로드) | 459 | 59,404 |
| `backend/CLAUDE.md` | 131 | 19,800 |
| `backend/AGENTS.md` | 2,727 | 332,433 |
| `docs/workflow/README.md` | 978 | 72,067 |
| `backend/infrastructure/jpa/AGENTS.md` | — | 436,058 |
| `backend/application-core/AGENTS.md` | — | 432,653 |

  - 추적되는 md는 172개, 36,646줄, 4.09MB입니다. java 4,765개의 합계 9.8MB의 약 42%입니다.
  - 결정 경위는 128건입니다(최대 0128, 중복 id 0건).
  - 2026-12-01 이후 커밋 135개 중 23개(17%)가 "결정 커밋 해시를 기입한다" 커밋입니다. `결정 커밋: 미정`은 2건 남아 있습니다.
- **왜 문제인가**: 400KB대 문서는 한 번에 읽히지 않아 "작업 전 해당 AGENTS.md를 읽는다"는 규칙이 실제로는 부분 읽기가 됩니다. 해시 기입 커밋은 이력에 잡음을 만들고, backend 경로면 O6의 CI까지 유발합니다.
- **개선 방향** (비용: 중간)
  - 루트 `CLAUDE.md`에서 검증 세션 전용 절, jar 장애 진단, 리포 구조 상세를 `docs/workflow`로 내리고 색인만 남깁니다.
  - 300KB 이상 AGENTS.md는 주제별로 나누거나 `## 결정 경위`를 별도 파일로 분리합니다.
  - `결정 커밋` 줄을 없애고 `git log -S 'decision-NNNN'`로 대체하면 후속 커밋이 없어집니다.

## O10. 문서의 깨진 링크, 낡은 실측 수치, 스스로 어긴 규칙

- **확신도**: 확인
- **근거**
  - 깨진 상대 링크(추적 md의 링크 1,110개 검사)
    - `backend/infrastructure/jpa/AGENTS.md` 4건: `../../docs/domain/{order,payment}.md#decision-00xx`. 올바른 경로는 `../../../docs/...`입니다.
    - `backend/application-core/AGENTS.md` 1건: `../docs/domain/payment.md#decision-0076`. 올바른 경로는 `../../docs/...`입니다.
    - `frontend/web/src/{actions,app,domains}/CLAUDE.md` 17건(9+7+1).
    - `#decision-NNNN` 앵커 불일치는 0건입니다.
  - 루트 `CLAUDE.md`의 "`@DisplayName` 324개 파일, `.because` 127건"은 현재 각각 512개 파일, 129건입니다.
  - 루트 `README.md`가 구조를 `backend/api/`로 적는데 그 디렉터리는 없습니다.
  - `frontend/admin/README.md`와 `frontend/ceo/README.md`는 업스트림 템플릿 소개문이 그대로입니다. `CONTRIBUTING.md`, `LICENSE`, 1.2MB `media/dashboard.png`도 마찬가지입니다.
  - `backend/batch-module/AGENTS.md` 본문에 "기존에는 스케줄러 5개가 web-api에 있었다 … 이동했다"는 이력 서술이 남아 있어 "본문은 현재 규칙만"이라는 규칙과 어긋납니다.
- **왜 문제인가**: AI 세션이 이 문서들을 근거로 판단하므로 틀린 경로와 수치가 작업 오류로 이어집니다.
- **개선 방향** (비용: 작음)
  - 깨진 링크 22건을 고칩니다.
  - 링크 검사를 가드 스크립트(CI의 python 단계)로 추가합니다.
  - `CLAUDE.md`에서 날짜 붙은 실측 수치를 빼고 재측정 명령만 남깁니다.

## O11. Gradle 빌드 속도 설정이 비어 있음

- **확신도**: 설정 부재는 확인. 실제 단축 폭은 추정입니다.
- **근거**
  - `backend/gradle.properties`가 없습니다. `org.gradle.parallel`, `org.gradle.caching`, `org.gradle.jvmargs`, configuration-cache가 모두 미설정입니다.
  - `build.gradle`은 41개입니다.
- **왜 문제인가**: 코드 변경마다 `내리기 → build → 다시 띄우기`를 하고 `build`가 테스트를 포함하므로, 빌드 시간이 매 작업의 대기 시간이 됩니다.
- **개선 방향** (비용: 작음): `gradle.properties`에 `org.gradle.parallel=true`, `org.gradle.caching=true`, 적절한 `jvmargs`를 넣고 테스트 태스크에 `maxParallelForks`를 줍니다. 같은 트리에서 여러 세션이 동시에 빌드하는 환경이라 QueryDSL 생성물 경합이 있는지 먼저 확인합니다.

## O12. 저장소 위생과 온보딩 경로

- **확신도**: 파일 존재와 크기는 확인. 대용량 폰트가 CSS에서 참조되는지는 확인하지 못했습니다.
- **근거**
  - `frontend/web/public/font/Spoqa…` 4개 파일이 각 29~30MB, 합계 약 119MB로 git에 들어 있습니다. 같은 디렉터리에 woff 4개(1.8MB)와 woff2 4개(1.2MB)가 따로 있습니다.
  - 루트 `README.md`는 19줄이고 훅 설정과 틀린 구조도만 있습니다. 실행 방법, 필수 도구, env 준비는 `CLAUDE.md`에 흩어져 있습니다.
  - 무시되고 있어 위험은 없지만 작업 트리에 `backend/.env-copy`와 `backend/json/`이 남아 있습니다.
  - `spring.sql.init.mode: always`(`application-mysql.yml`)는 클래스패스에 sql이 없어 지금은 아무 일도 하지 않습니다. 누군가 리소스에 sql을 넣으면 매 부팅마다 실행되는 설정입니다.
- **개선 방향** (비용: 작음): 원본 폰트가 쓰이지 않으면 추적에서 뺍니다(이력 정리는 별도 판단). README를 "필수 도구 → env → DB 스키마 → 빌드·기동 → 훅" 순으로 다시 씁니다. `sql.init.mode`를 제거합니다.

## 조사했지만 문제없던 영역

- **backend 단위 테스트의 CI 실행**: `./gradlew build`가 전 모듈 단위 테스트와 ArchUnit 가드를 돌리고 통합 테스트 6개 태스크도 실행합니다. Gradle 캐시, 실패 시 리포트 업로드, Discord 알림, 30분 타임아웃, 최소 권한이 갖춰져 있습니다.
- **`@Disabled`·`@Ignore` 잔재**: 0건입니다.
- **빈 껍데기 `contextLoads`**: `{Web,Admin,Ceo}ApiApplicationTests` 3개가 빈 메서드로 남아 있습니다. 실제 컨텍스트 기동은 앱별 `ContextBootIntegrationTest` 4개가 검증하므로 빈 파일 3개만 지우면 됩니다.
- **`import_order.py` 안내**: 본문 안내는 이미 지워졌습니다. 문서가 안내하는 스크립트(`backend/scripts/integration_guard.py`, `.claude/hooks/*.py` 3개)는 모두 실재합니다.
- **결정 번호 체계**: 128건, 중복 id 0건, 앵커 불일치 0건입니다.
- **커밋된 빌드 산출물·비밀**: `build/`, `.next`, `node_modules`, `.env`, `backend/secrets/` 등이 모두 추적되지 않습니다.
- **통합 테스트와 스키마의 정합**: 통합 테스트가 `schema.sql`을 Testcontainers MySQL에 적용하고 `validate`로 부팅하므로 "엔티티 ↔ schema.sql" 드리프트는 CI가 잡습니다. 잡지 못하는 것은 O2의 "schema.sql ↔ 실제 DB"입니다.
- **`integration_guard.py` 자체 품질**: 315줄에 단위 테스트 346줄이 있고 CI에서 실행됩니다.
- **HikariCP 설정**: 풀 크기, 타임아웃, keepalive가 환경변수로 노출돼 있습니다.

## 확인하지 못한 것

- GitHub Actions의 실제 실행 이력, 소요 시간, 실패율
- 운영 환경의 실제 배포 방식과 로그 수집·알림 구성
- 운영·로컬 DB의 실제 스키마 상태
- 빌드와 테스트의 실제 소요 시간
