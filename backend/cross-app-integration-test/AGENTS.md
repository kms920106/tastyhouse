# cross-app-integration-test

## 목적

**같은 코어 경로를 두 앱이 함께 쓰는 경합**을, 두 앱의 실행 jar(`web-api`·`admin-api` bootJar)를 운영과 같은 `java -jar`로 함께 띄워 HTTP로 검증하는 **테스트 전용 모듈**입니다. 첫 대상은 회원(web-api)과 관리자(admin-api)가 같은 결제를 동시에 취소하는 경합입니다([결정 0100](../AGENTS.md#decision-0100)).

- 막는 사고: 회원과 관리자가 같은 결제를 동시에 취소할 때 토스 취소가 2회 나가거나 쿠폰·포인트가 2회 반환되는 회귀
- 사용자 피해: 회사가 환불액·쿠폰·포인트를 이중으로 잃거나, 같은 주문 혜택이 두 번 돌아가 장부가 어긋남
- 피해 등급: 돈

앱 하나를 `@SpringBootTest`로 띄우는 각 앱의 "앱 수준 통합 테스트"와 달리, 이 모듈은 **앱 밖에서 앱 두 개를 자식 프로세스로** 띄웁니다. 실행 코드가 서로 다른 경합(batch 잡 × web 승인)은 이 모듈이 아니라 [결정 0099](../AGENTS.md#decision-0099)의 JDBC 대역 분담으로 검증합니다.

## 이 모듈은 backend 프로젝트를 의존하지 않는다

`build.gradle`에 `project(':...')` 의존이 **0개**입니다. 앱 코드는 `:web-api:bootJar`·`:admin-api:bootJar`가 만든 **jar 파일로만** 쓰고(`integrationTest`가 두 태스크에 `dependsOn`), 계약은 HTTP와 DB 스키마(`backend/schema.sql`)뿐입니다.

- 그래서 앱 내부 타입(domain·application)에 결합하지 않고, `ApplicationModuleClasspathTest` 계열 가드가 필요 없습니다.
- 두 앱을 한 클래스패스·한 컨텍스트에 올리는 방식은 다른 앱 application 모듈의 혼입을 막는 `ApplicationModuleClasspathTest`와 필터 없는 `ApplicationLayerScanConfig` 스캔 때문에 운영에 없는 빈 조합이 됩니다. 프로세스로 띄우면 각 앱이 운영과 같은 조립 루트로 뜹니다.
- 접미어 없는 bootJar(`{모듈}-{버전}.jar`)를 씁니다. `-plain.jar`는 실행 대상이 아닙니다.

## 실행

보통은 리포 루트의 `python3 backend/scripts/integration_guard.py run`이 변경 경로로 대상을 판정해 실행하고 스탬프를 남깁니다([결정 0091](../AGENTS.md#decision-0091)). 이 모듈 자체 변경, `backend/schema.sql` 변경(`CrossAppFixtures`가 이 스키마에 컬럼명으로 INSERT하므로 컬럼 변경에 깨질 수 있습니다)과, web·admin 통합 테스트 대상 경로 가운데 `payment`·`pg`·`tosspayments`·`coupon`·`point`·`order` 패키지 변경이 대상입니다. 한 태스크만 직접 돌릴 때는 다음 명령을 씁니다.

```bash
cd backend
DOCKER_HOST=unix://$HOME/.docker/run/docker.sock \
TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock \
./gradlew :cross-app-integration-test:integrationTest
```

- `@Tag("integration")`이라 `./gradlew build`에는 포함되지 않습니다.
- **같은 워킹트리에서 다른 세션이 web-api·admin-api jar를 실행 중이면** 이 태스크의 `bootJar`가 그 jar를 덮어씁니다(루트 `CLAUDE.md` "재빌드 전에 실행 중인 프로세스를 먼저 내립니다"). 결제·쿠폰·포인트·주문 변경이면 `integration_guard.py run`도 이 태스크를 돌리므로, 직접 실행할 때와 guard를 돌릴 때 모두 먼저 `pgrep -lf 'web-api-.*\.jar'`·`pgrep -lf 'admin-api-.*\.jar'`로 확인합니다. 반대 방향(테스트 도중 다른 세션의 재빌드)은 막아 둡니다 — 테스트는 bootJar를 `build/cross-app/{web|admin}-app.jar`로 **복사한 뒤 복사본을 실행**합니다.
- 실측 소요 시간(2026-12-20, 로컬 macOS·Docker Desktop): 테스트 61초(두 앱 병렬 기동 약 55초 + 시나리오 10건 약 6초), `bootJar` 빌드를 포함한 Gradle 전체 1분 33초. CI `timeout-minutes: 30`은 바꾸지 않았습니다.

## 파일

| 파일 (`backend/cross-app-integration-test/src/test/java/com/tastyhouse/crossapp/`) | 역할 |
|---|---|
| `support/CrossAppIntegrationSupport` | 모든 테스트의 부모(abstract, `@Tag("integration")`). JVM당 한 번 `CrossAppEnvironment`를 띄우고, 테스트마다 두 프로세스 생존 확인 + DB 정리 + 가짜 토스 초기화 |
| `support/CrossAppEnvironment` | 컨테이너·`schema.sql` 적용·회원/가게 시드·가짜 토스·두 앱 병렬 기동·로그인을 한 번에 준비한다. 띄운 자원을 시작 순서의 역순으로 정리하는 목록을 들고 있어, 기동 도중 실패하면 그 자리에서 이미 띄운 것만 내리고, 정상 기동이면 JVM 종료 훅에서 내린다. `CrossAppIntegrationSupport`는 첫 기동 실패를 기억해 다음 테스트가 120초 기동을 반복하지 않고 같은 원인으로 바로 실패한다 |
| `support/AppProcess` | jar 하나를 자식 프로세스로 띄우고(아래 표), 로그 마커를 기다리고, 내린다. `countLogOccurrences(marker)`는 그 프로세스 로그 파일 전체에서 마커 개수를 센다(테스트가 다른 패키지에서 쓰므로 클래스와 이 메서드만 `public`). 같은 JVM의 앞선 테스트가 남긴 로그가 쌓여 있으므로 **실행 전후 차이로** 센다. 부모 클래스가 web 프로세스를 `webApp` 필드로 노출한다 |
| `support/FakeTossServer` · `FakeTossCancelRequest` | JDK `HttpServer` 가짜 토스와 받은 취소 요청 기록 |
| `support/CrossAppFixtures` | JDBC 정리·시드·조회 헬퍼. admin-api `IntegrationFixtures`의 SQL을 옮겨 썼다(앱별 기반 원칙, [결정 0085](../AGENTS.md#decision-0085)) |
| `support/ApiClient` · `ApiResult` | `java.net.http` 로그인·취소·관리자 주문 상태 변경(`adminChangeStatus(orderId, status)` — `PATCH /api/orders/v1/{id}/status`, `adminCancel`은 이것에 `CANCELLED`를 넘김) 호출(요청 타임아웃 30초). `ApiResult.code`는 `data.code`가 있으면 그것, 없으면 `errorCode` |
| `payment/MemberAdminConcurrentCancelIntegrationTest` | 시나리오 C1~C7 |

패키지 루트 `com.tastyhouse.crossapp`은 import 순서 규칙의 5순위 세그먼트입니다(`backend/docs/conventions/code-style.md` 순위 표, `ImportOrderConventionTest#TOP_SEGMENT_RANK`).

## 준비 순서 (JVM당 한 번)

1. Testcontainers `mysql:8.0`·`redis:7` 싱글턴 기동. 앱 통합 테스트의 `IntegrationTestSupport`와 같은 이미지·같은 이유로 `@Container`를 쓰지 않습니다.
2. `backend/schema.sql`을 `ScriptUtils`로 컨테이너 DB에 적용합니다. **두 앱이 `ddl-auto: validate`로 뜨므로 반드시 기동 전에** 적용합니다.
3. 회원 1명(`MEMBER.password`에 BCrypt 해시)·가게 1개 시드, 가짜 토스 기동(포트 0).
4. 두 앱을 **병렬로** 기동하고 아래 마커를 기다립니다.
5. 회원·관리자 로그인 1회씩. **로그인은 JVM당 1회**입니다. 두 앱의 로그인에 `@RateLimit(limit = 10, windowSeconds = 60, keyType = IP)`가 있어 테스트마다 로그인하면 반복 실행에서 429가 납니다.

테스트마다(`@BeforeEach`) `PAYMENT_BENEFIT_SETTLEMENT`·`PAYMENT_REFUND`·`PAYMENT`·`ORDERS`·`POINT_HISTORY`·`POINT`·`MEMBER_COUPON`·`COUPON`을 이 순서로 `DELETE`합니다. 회원·가게·`ADMIN` 행은 남깁니다(로그인 토큰이 그 행을 가리킵니다). 앱 기동이 무거워 테스트마다 다시 띄우지 않습니다.

## 자식 프로세스 규칙 (`AppProcess`)

| 항목 | 값 | 이유 |
|---|---|---|
| 명령 | `{java.home}/bin/java -jar {jar} --server.port={빈 포트}` + 아래 인자 | 운영과 같은 `java -jar`. 빈 포트는 `ServerSocket(0)`으로 얻는다 |
| 작업 디렉터리 | `build/cross-app/{web\|admin}`(빈 디렉터리) | 각 앱 `application.yml`의 `optional:file:.env`·`optional:file:backend/.env`가 **로컬 DB 접속 정보를 읽지 않게** 리포 루트·`backend` 밖에서 실행한다(루트 `CLAUDE.md` "실행 디렉터리(CWD) 주의" 절의 반대 방향 활용) |
| 환경변수 상속 | `ProcessBuilder#environment().clear()` 후 `PATH`·`HOME`과 아래 키만 | 개발자 셸의 `SPRING_PROFILES_ACTIVE`·`DB_URL` 같은 값이 섞여 로컬 DB에 붙는 사고를 막는다 |
| DB | `DB_URL`·`DB_USERNAME`·`DB_PASSWORD` = 컨테이너 값 | 로컬 DB에 붙지 않음을 보장 |
| Redis | `REDIS_HOST`·`REDIS_PORT` = 컨테이너 값 | `infrastructure/redis`의 `application-redis.yml` 키 |
| 토스 | `--pg.tosspayments.base-url=http://localhost:{가짜 토스 포트}`, `TOSS_SECRET_KEY=test_sk_crossapp` | `TossPaymentProperties.baseUrl`. 실제 `TossPaymentClient`·`TossPaymentGatewayAdapter`가 가짜 서버로 간다 |
| 파일 저장소 | `--file.provider=firebase`, `FIREBASE_STORAGE_BUCKET=crossapp-bucket`, `SECRETS_DIR=build/cross-app/secrets` 아래 `firebase/service-account`에 **테스트가 생성한 RSA 키로 만든 가짜 서비스 계정 JSON** | `FileUploadService`가 `FileStoragePort`를 필수로 받으므로 `file.provider: none`이면 jar가 뜨지 않는다. `FirebaseStorageConfig#firebaseApp`은 키를 파싱만 하고, `FirebaseFileStorage`는 업로드 시점에만 버킷에 접근하므로 네트워크 없이 운영 배선 그대로 뜬다 |
| web 전용 더미 | `JWT_SECRET_WEB`, `MAIL_SENDER_ADDRESS`, `SMS_SENDER_NUMBER`, `GMAIL_USERNAME`, `GMAIL_APP_PASSWORD`, `SOLAPI_API_KEY`, `SOLAPI_API_SECRET`, `KAKAO_*`, `NAVER_*`, `APPLE_*`, `FACEBOOK_*` | `backend/web-api/src/test/resources/application-integration.yml`의 더미 키와 같다(그 yml은 jar에 없으므로 환경변수로 넘긴다) |
| admin 전용 | `JWT_SECRET_ADMIN`, `ADMIN_SEED_USERNAME=crossapp-admin`, `ADMIN_SEED_PASSWORD=crossapp-seed-password` | `AdminSeeder`는 비밀번호 기본값 `__UNSET__`이면 기동을 거부한다 |
| 로그 | stdout·stderr를 `build/cross-app/{web\|admin}.log`로 | 실패 원인 확인. CI 실패 아티팩트에 포함된다 |
| 기동 판정 | 로그에 `Started WebApiApplication`·`Started AdminApiApplication`이 나올 때까지 최대 120초. 그 전에 프로세스가 끝나면 로그 마지막 50줄을 담아 즉시 실패 | 포트 LISTEN이 아니라 마커로 판정한다(루트 `CLAUDE.md` 규칙) |
| admin 시드 완료 판정 | 마커 뒤 로그에 `[AdminSeeder]` 줄(생성 완료 또는 이미 존재)이 나올 때까지 최대 30초, 그 뒤에도 관리자 로그인이 401이면 1초 간격으로 최대 10초 재시도 | `AdminSeeder`는 `ApplicationRunner`라 `Started` 마커를 찍은 **뒤**에 돈다. 마커만 보고 로그인하면 시드 INSERT 전에 도착해 401이 날 수 있다 |
| 실행 파일 | bootJar를 `build/cross-app/{web\|admin}-app.jar`로 복사해 그 복사본을 실행 | 테스트 도중 다른 세션이 bootJar를 다시 만들어도 실행 중 jar가 덮어써지지 않는다(덮어쓰면 lazy 클래스 로딩이 깨진다) |
| 종료 | `destroy()` → 10초 대기 → `destroyForcibly()` | 고아 프로세스 방지. 정리는 JVM 종료 훅에 기대므로 테스트 JVM이 SIGKILL로 죽으면(Gradle 강제 취소, CI 타임아웃) 두 자식 프로세스가 남는다. 그때는 `pgrep -lf 'cross-app/.*-app\.jar'`로 찾아 내린다 |

비밀값은 전부 테스트 전용 더미이고 산출물·로그에 실제 시크릿이 들어가지 않습니다.

**기동이 실패하면 대개 새 필수 환경변수입니다.** 두 앱의 `application*.yml`이나 `infrastructure:*`의 yml에 기본값 없는 `${KEY}`가 생기면 jar가 뜨지 않습니다. `build/cross-app/{web|admin}.log`의 `Could not resolve placeholder`를 찾아 위 표와 `CrossAppEnvironment`의 환경변수 목록에 추가합니다. 앱 설정 변경은 `integration_guard.py`의 이 모듈 대상 판정에 들지 않으므로(가드 비용을 줄이려는 의도된 범위 축소) 이 깨짐은 push 뒤 CI에서 드러날 수 있습니다.

## 가짜 토스 (`FakeTossServer`)

| 요청 | 기본 응답 | 기록 |
|---|---|---|
| `POST /v1/payments/{paymentKey}/cancel` | 200, `{"paymentKey","orderId"(등록한 pg_order_id),"status":"CANCELED","totalAmount","balanceAmount":0}` | 경로의 `paymentKey`, 본문의 `cancelReason`·`refundableAmount`, 받은 시각 |
| `GET /v1/payments/orders/{orderId}` | 등록한 결제면 200 `status: CANCELED`, 아니면 404 `NOT_FOUND_PAYMENT` | 호출 수 |

- 테스트는 시드 직후 `registerPayment(pg_tid, pg_order_id, 금액)`으로 결제를 등록합니다. 조회 응답의 `orderId`·`paymentKey`가 시드와 같아야 `TossPaymentGatewayAdapter#lookupCancellation`이 같은 결제로 인정합니다.
- 성공 본문에는 `code`를 넣지 않습니다. `TossPaymentConfirmResponse#isError`가 `code != null`로 실패를 판정합니다.
- `holdCancel()`은 다음 취소 요청 하나를 **응답 직전에 붙잡습니다.** `awaitCancelEntered(timeout)`로 "승자가 토스에 들어갔다"를 확인하고 `releaseCancel()`로 풉니다. 붙잡는 시간은 최대 8초로, 토스 읽기 타임아웃(10초, `infrastructure/restclient`의 `RestClient.Builder` customizer)보다 짧습니다.
- `HttpServer#setExecutor(Executors.newCachedThreadPool())`를 지정합니다. 지정하지 않으면 디스패처 스레드 하나가 모든 요청을 처리해, 붙잡은 동안 다른 요청까지 막힙니다.
- 실제 토스의 동시 취소 거절(403 `FORBIDDEN_CONSECUTIVE_REQUEST`)은 흉내 내지 않습니다. 이 테스트는 "우리 쪽이 토스에 1회만 보낸다"를 단언합니다.

## 시나리오 (`MemberAdminConcurrentCancelIntegrationTest`)

**공통 시드**: 쿠폰 할인 1,000원 사용(`MEMBER_COUPON.is_used=1`), 사용 포인트 500, 상품 10,000원 → 결제 8,500원, `CONFIRMED` 주문 + `COMPLETED` 토스 결제. C1~C5는 `ORDERS.earned_point=200`, 시작 잔액 `POINT.available_points=700`.

- **`earned_point=200`은 회수 분기를 밟기 위한 픽스처 가정입니다.** 실제 온라인 토스 결제는 주문 생성 때 `earned_point`가 0이고(`OrderPlacementService`) 적립은 현장 결제만 합니다. 취소 리스너 `PaymentEventListener`의 적립 회수 분기(`ON_SITE_EARN` 정산 행이 없으면 `PointLedgerService#reclaimEarnedPoints`)를 밟아 "회수도 한 번만"을 단언하려고 넣습니다.
- C6은 `earned_point=0`, 시작 잔액 500입니다. 미결제 주문에서 적립 회수를 기대값으로 굳히지 않기 위해서입니다.

**"한 번만" 단언 묶음(`assertCancelledOnce`)**: 토스 취소 요청 1회(경로 `paymentKey == pg_tid`, 본문 `refundableAmount == 8500`) · 결제·주문 `CANCELLED` · 쿠폰 `is_used = 0` · 잔액 700 + 500 − 200 = 1,000 · `POINT_HISTORY` `REFUND`·`결제 취소 환불` 1행(500) · `USE`·`결제 취소 적립금 회수` 1행(−200) · `PAYMENT_BENEFIT_SETTLEMENT` `CANCELLATION` 1행 `COMPLETED`·`settled_at` 있음. 정산 리스너가 커밋 뒤에 돌므로 단언 전에 정산 행 `COMPLETED`를 최대 5초 폴링하고(시간 안에 안 되면 현재 정산 행을 담아 실패), 첫 완료를 본 뒤에도 1초를 더 기다린 다음 셉니다. 진 쪽 요청이 늦게 한 번 더 반영하는 중복을 "아직 1건"으로 놓치지 않기 위해서입니다.

| ID | 조작 | 기대 결과 |
|---|---|---|
| C1 (`@RepeatedTest(5)`) | 시작 래치로 회원 취소·관리자 취소 HTTP를 동시에 보냄 | 승자 정확히 1(회원 200 `SUCCESS` 또는 관리자 200). 진 쪽: 회원이면 200 `ALREADY_CANCELLED` 또는 409 `PAYMENT_CANCEL_UNCONFIRMED`, 관리자면 409이고 `errorCode` ∈ {`ORDER_ALREADY_CANCELLED`, `ORDER_CANCEL_CONFLICT`, `PAYMENT_CANCEL_UNCONFIRMED`}. `assertCancelledOnce` |
| C2 | `holdCancel` → 회원 취소 비동기 → 토스 진입 확인 → 관리자 취소 → 해제 | 관리자 409 `PAYMENT_CANCEL_UNCONFIRMED`, 그 시점 토스 취소 1·조회 0. 회원 200 `SUCCESS`. `assertCancelledOnce` |
| C3 | C2의 반대 | 회원 409 `PAYMENT_CANCEL_UNCONFIRMED`, 토스 1·조회 0. 관리자 200. `assertCancelledOnce` |
| C4 | 회원 취소 200 `SUCCESS` → 관리자 취소 | 관리자 409 `ORDER_ALREADY_CANCELLED`. `assertCancelledOnce` |
| C5 | 관리자 200 → 회원 취소 | 회원 200 `ALREADY_CANCELLED`. `assertCancelledOnce` |
| C6 | `PENDING` 주문 + `pg_provider` NULL `PENDING` 결제, 동시 취소 | 승자 1, 토스 요청 0. 결제·주문 `CANCELLED`, 쿠폰 복원, 잔액 1,000, `REFUND` 1행(500), 회수 0행, `CANCELLATION` 1행 `COMPLETED` |
| C7 (**현행 결함 고정**) | `holdCancel` → 회원 취소 비동기 → 토스 진입 확인 → 관리자 `adminChangeStatus(orderId, "PREPARING")` → 해제 | 관리자 200. 회원 200 `ALREADY_PREPARING`, 토스 취소 1회, web 로그 `PG_DB_MISMATCH` 실행 전 대비 +1(최대 5초 폴링). 결제 `COMPLETED`·주문 `PREPARING`·쿠폰 사용 중·잔액 700 그대로·`REFUND`/회수 이력 0행·정산 0행. 허용 대조 C1 |

- C1은 순서가 비결정이라 결과 집합으로 단언하고 5회 반복합니다. 로컬 실측에서는 5회 모두 회원이 이겼으므로, C1 통과가 "두 순서 모두 안전"을 증명하지는 않습니다. "리스가 다른 앱의 요청까지 막는다"는 결정론적 증거는 두 방향을 각각 고정한 C2·C3입니다(web-api D1a의 교차 앱판).
- 409 거절 단언은 모두 같은 테스트 안의 200 승자와 짝입니다([가드·통합 테스트 추가 판단 기준](../AGENTS.md#가드통합-테스트-추가-판단-기준-사용자-피해-질문) 3번, 허용 대조).
- C6은 리스를 쓰지 않는 경로(PG 미호출)가 결제 → 주문 `FOR UPDATE` 잠금 순서와 재판정만으로 직렬화되는지 확인합니다.
- **C7은 사고를 막는 테스트가 아니라 현행 동작을 고정하는 테스트입니다.** 회원 취소(`PaymentCancellationProcessor#cancel`)는 PG 취소 응답을 기다리는 동안 주문 행 잠금을 쥐지 않고, 관리자 `PREPARING` 전이(`OrderManagementStatusTransitionService#changeStatus`)는 결제를 보지 않으므로 그 사이에 통과합니다. PG 취소 뒤 새 트랜잭션의 재판정이 주문 `PREPARING`을 보고 `ALREADY_PREPARING`으로 거절하면서 `PG_DB_MISMATCH`를 남깁니다. 결과는 "카드는 환불됐는데 주문은 조리 진행"이고, 운영자는 이 로그로만 알 수 있습니다. 목적은 (1) 재판정이 PG 취소 뒤에도 주문 상태를 다시 본다는 것을 실제 관리자 HTTP 경로로 확인하고(web-api `PaymentCancelPgFailureIntegrationTest` C9는 PG 스텁 안에서 SQL로 흉내 냄), (2) 불일치가 조용히 다른 모습으로 바뀌는 회귀(특히 `PG_DB_MISMATCH` 로그 소실)를 잡는 것입니다. 해소 방안(PG 취소 중 조리 시작 차단, 재판정 거절 시 취소 쪽으로 종결 등)은 사람의 결정이 필요한 별도 플랜 후보이며, 동작을 바꾸면 C7 기대값도 함께 바꿉니다.
