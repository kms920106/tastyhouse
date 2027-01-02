<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-08-02 -->

# api-common-module

## Purpose
`web-api`·`admin-api`·`ceo-api`가 공유하는 **HTTP 경계 공용 플럼빙 라이브러리 모듈**(`java-library`). 세 모듈에 **package 선언 1줄만 다른 완전 복제**로 존재하던 응답 래퍼·페이징 요청·전역 예외 핸들러·rate limit 표현 계약을 단독 소유한다.

복제를 방치하면 한쪽만 고쳐지는 드리프트가 생긴다. 이 모듈은 domain 어댑터가 아니라 presentation 공유 유틸이므로 `security-module` 선례대로 `implementation`으로 노출되고 `bootJar`가 비활성이다([결정 0003](#decision-0003)).

**통합 판정 기준은 "완전 동일"뿐이다** — 의미 있는 차이가 한 줄이라도 있으면(응답 계약·`@Schema` 문구 포함) 통합하지 않는다. 유지되는 복제 목록과 그 사유는 루트 [CLAUDE.md](../CLAUDE.md)의 "api 모듈 공용 플럼빙 소유 규칙" 절에 표로 관리한다.

## Key Files
| File | Description |
|------|-------------|
| `build.gradle` | `java-library` + web/validation/aop starter, springdoc. 내부 의존은 `application-core`(**api** — 공개 시그니처에 `PageResult` 노출. 핸들러는 `ErrorResponses`를 쓰고, 필터·핸들러 에러 상수는 이 모듈의 `ApiErrorCode`다)와 `security-core`(implementation)다. **`domain`과 `infrastructure:redis`는 의존하지 않는다.** `bootJar` 비활성 |
| `src/main/resources/application-api-common.yml` | springdoc 스위치 — `springdoc.api-docs.enabled`·`springdoc.swagger-ui.enabled`를 `${SPRINGDOC_ENABLED:false}`로 둔다. springdoc 의존을 이 모듈이 소유하므로 설정값도 여기 둔다. web/admin/ceo-api가 `spring.config.import`로 로딩하고, 3앱 `SecurityConfig`는 같은 키로 swagger permitAll을 조건부로 건다. 가드는 `SpringdocYmlTest` |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `src/main/java/com/tastyhouse/apicommon/common/` | `ApiResponse<T>`(성공 응답 + `Pagination`), `PaginationResponse<T>`(표준 4필드 페이징), `PageRequest`(`@ModelAttribute` 페이징 요청) |
| `src/main/java/com/tastyhouse/apicommon/exception/` | `GlobalExceptionHandler`(`@RestControllerAdvice`) — admin-api·ceo-api 부트스트랩의 중첩 `ModuleScanConfig`가 이 패키지를 스캔해 직접 등록한다(빈 이름 `globalExceptionHandler`). web-api는 자체 핸들러가 있어 이 패키지를 스캔하지 않는다. `ApiErrorCode`·`ProblemDetails`도 여기 있다 |
| `src/main/java/com/tastyhouse/apicommon/ratelimit/` | rate limit **표현 관심사 전부** — `@RateLimit`·`RateLimitKeyType`·`RateLimitAspect`(키 조립: IP·요청 필드 해석)·`RateLimitException`·`ApiCommonRateLimitConfig`. 카운터 계약 `RateLimitCounterPort`는 **`security-core`(`com.tastyhouse.security.ratelimit`) 소유**(아래 [security-core에 두는 이유](#ratelimitcounterport를-security-core로-옮긴-이유)), 카운터 구현은 `infrastructure:redis`의 `RedisRateLimitCounter` |
| `src/main/java/com/tastyhouse/apicommon/identifier/` | 경로 변수·요청 파라미터의 0 이하 ID를 400으로 거절하는 `PositiveIdInterceptor`와 등록 설정 `ApiCommonIdentifierConfig`. Request 본문·검색 조건의 ID는 각 Request record의 `@Positive`가 맡는다 |

## 등록 방식 — 앱 `ModuleScanConfig`의 패키지 스캔

이 모듈은 스스로를 등록하지 않는다(imports 파일 없음). 각 앱 부트스트랩의 중첩 `ModuleScanConfig`가 이 모듈의 패키지를 **문자열로 골라 스캔**하고, 앱별 차이는 **스캔 범위**로 표현한다. 빈 존재 조건(`@ConditionalOnMissingBean`/`@ConditionalOnBean`)은 일반 `@Configuration`에서 처리 순서에 좌우돼 믿을 수 없어 쓰지 않는다([결정 0038](../AGENTS.md#decision-0038)).

| 대상 | 등록 방식 |
|---|---|
| 예외 핸들러 `GlobalExceptionHandler`(`@RestControllerAdvice`) | admin·ceo의 `ModuleScanConfig`가 `com.tastyhouse.apicommon.exception`을 스캔해 직접 등록한다(빈 이름 `globalExceptionHandler`, 주입처 없음). web은 그 패키지를 스캔하지 않는다 |
| rate limit aspect | **`ApiCommonRateLimitConfig`**(`@Configuration(proxyBeanMethods = false)` + `@ConditionalOnWebApplication(SERVLET)`)의 `@Bean RateLimitAspect`. web·admin·ceo의 `ModuleScanConfig`가 `com.tastyhouse.apicommon.ratelimit`을 스캔해 등록한다(스캔하는 세 앱은 전부 Redis 카운터를 갖는다) |
| ID 검사 인터셉터 | **`ApiCommonIdentifierConfig`**(`WebMvcConfigurer` + `@ConditionalOnWebApplication(SERVLET)`)가 `addInterceptors`로 등록한다. web·admin·ceo의 `ModuleScanConfig`가 `com.tastyhouse.apicommon.identifier`를 스캔한다 |
| 앱의 배선 | 각 앱 `ModuleScanConfig`의 패키지 문자열 2~3항목. 문자열이라 `implementation` 의존 그대로 컴파일 게이트와 무관하다 |

- **web 자체 핸들러와 공용 핸들러가 조용히 겹치지 않는다** — 둘 다 기본 빈 이름이 `globalExceptionHandler`이므로, web이 실수로 `apicommon.exception`을 스캔하면 이름이 겹쳐 스캔 시점에 기동이 실패한다.

## 앱별 등록 현황

"어느 앱이 어느 패키지를 스캔하는가"가 런타임 동작을 결정한다.

| 앱 | `globalExceptionHandler`(공용) | `rateLimitAspect` | ID 검사 인터셉터 |
|---|---|---|---|
| `AdminApiApplication` / `CeoApiApplication` | 등록 — `apicommon.exception` 스캔 | 등록 — `apicommon.ratelimit` 스캔 | 등록 — `apicommon.identifier` 스캔 |
| `WebApiApplication` | 미등록 — 스캔 안 함(같은 이름의 빈은 web 자체 `webapi.exception.GlobalExceptionHandler`) | 등록 — 스캔 | 등록 — 스캔 |
| `BatchApplication` | 미등록 — 스캔 안 함(jar도 클래스패스에 없다) | 미등록 — 동일 | 미등록 — 동일 |

목록은 각 앱 `ApplicationLayerScanConfigTest`의 `assertScansModulesWithoutFilters`가 정확 일치로 검사한다.

## 여기에 두면 안 되는 것
- **모듈마다 내용이 다른 정책 파일** — `SecurityConfig`(필터체인·인가 정책), `PublicPaths`(공개 경로 목록: web은 HTTP 메서드별 허용 목록 5개 배열, admin/ceo는 인증 경로 `PATTERNS`와 조건부 `SWAGGER_PATTERNS`), `TokenService`/`AuthService`(인증 주체 `Admin`/`Ceo`와 JWT 시크릿이 분리되어야 함).
- **필드 셋이나 `@Schema` 문구가 다른 응답 record** — 예: `ShopDetailResponse`(admin은 감사 시각, ceo는 `trademarkImageUrl`/`hidden`), `ShopAmenityResponse`("가게" vs "내 가게").
- **도메인 포트가 있는 기술 어댑터** — 그것은 외부 연동 모듈(`infrastructure:restclient` 코어 + `infrastructure:{firebase,aws-s3,aws-ses,aws-sns,kakao-oauth,naver-oauth,apple-oauth,facebook-oauth,pg,tosspayments,mail,javamail,sms,solapi,bbq,admdongkor}` 어댑터)이나 `infrastructure:jpa`(DB 어댑터) 소관이다.
- **기술 구현체** — 이 모듈은 rate limit의 표현(애노테이션·aspect·예외)만 두고, 카운터 계약(`RateLimitCounterPort`)은 `security-core`가, 구현은 인프라 모듈이 맡는다. 표현 계층이 인프라 모듈을 의존하면 표현 → 구현 역방향 의존이 생긴다.

## Dependencies

### Internal
- `application-core` (**api**). `PaginationResponse.from(PageResult<T>)`의 공개 시그니처에 `com.tastyhouse.application.shared.port.out.page.PageResult`가 노출되므로 `api`로 둔다.
  - **표현 계층은 `domain`을 보지 않는다.** 예외 판정은 `com.tastyhouse.application.shared.error.ErrorResponses#resolve`, 표현 계층이 직접 쓰는 에러 상수는 이 모듈의 `com.tastyhouse.apicommon.exception.ApiErrorCode`(`RATE_LIMIT_EXCEEDED`·`ACCESS_DENIED`·`AUTH_REQUIRED`·`INVALID_INPUT`)다. `application-core`는 `domain`을 `implementation`으로만 가지므로 presentation 컴파일 클래스패스에 `domain`이 없다([결정 0025](../AGENTS.md#decision-0025)).
  - `domain`이 되돌아오는 회귀는 `src/test/java/com/tastyhouse/apicommon/architecture/LayerRulesTest.java` → `shouldNotDependOnDomain`이 잡는다(이 모듈 전체 ✗ `com.tastyhouse.domain..`).
- `security-core` (implementation) — `RateLimitAspect`·`ApiCommonRateLimitConfig`가 쓰는 `RateLimitCounterPort`의 소유 모듈. `api`로 노출하지 않는다 — web·admin·ceo는 `security-module`의 `api project(':security-core')`로 이미 이 모듈을 받는다. 부수적으로 compileClasspath에 `jjwt-api`가 security-core를 통해 전이로 실리는데 허용 범위다(`spring-security-core`는 원래 직접 선언돼 있다).
- **`infrastructure:redis`는 main·test 어느 클래스패스에도 없다.** 방향은 **`infrastructure:redis` → `security-core` ← `api-common-module`** 이다 — redis도 이 모듈을 모르고, 이 모듈도 redis를 모른다([결정 0023](../security-core/AGENTS.md#decision-0023)).

### External
- `spring-boot-starter-web`·`spring-boot-starter-validation` (**api**) — `@RestControllerAdvice`. 소비 모듈도 각자 선언하지만 중복은 무해하다
- `springdoc-openapi-starter-webmvc-ui` (**api**, 버전은 루트 `ext.springdocVersion`) — 공용 응답 record가 `@Schema`를 갖는다
- `spring-security-core` (implementation) — `GlobalExceptionHandler`가 다루는 것은 core 예외 5종(`AccessDenied`/`BadCredentials`/`Disabled`/`Locked`/`Authentication`)뿐이라 starter 전체 대신 core만 선언한다
- `spring-boot-starter-aop` (**implementation** — 의도적) — `RateLimitAspect`의 `@Aspect`/`@Before`. 소비 앱이 컴파일에 필요한 것은 `@RateLimit` 애노테이션(이 모듈 소유)뿐이고, 런타임 AOP 활성화(aspectjweaver → `AopAutoConfiguration`)는 `logging-module`이 `starter-aop`를 `api`로 노출해 이미 3개 앱 클래스패스에 올려준다. **그 노출이 `implementation`으로 좁아지면 이 선언을 `api`로 승격해야 한다** — 그때 앱은 계속 컴파일되지만 aspect가 프록시되지 않아 `@RateLimit`이 조용히 무시된다

**이 모듈은 실행 단위가 아니다** — `bootJar` 비활성 + plain jar(`security-module` 선례).

## 봉인·가드 목록

<!-- 분류 A. 코드 변경을 금지·제약하는 항목. 역참조 앵커 필수 -->

### rate limit aspect에 프로퍼티 스위치를 두지 않는다

**대상**: `backend/api-common-module/src/main/java/com/tastyhouse/apicommon/ratelimit/ApiCommonRateLimitConfig.java`
→ 클래스 선언 / `rateLimitAspect(RateLimitCounterPort)`

web-api뿐 아니라 admin-api·ceo-api의 로그인 엔드포인트도 `@RateLimit(IP, 10회/60초)`로 이 aspect에
의존한다. **앱별 on/off 프로퍼티는 그 보호를 조용히 제거하는 보안 회귀**가 되므로 추가하지 않는다.
등록 조건은 "`apicommon.ratelimit`을 스캔 목록에 둔 서블릿 앱"뿐이다. 끄려고 그 앱 `ModuleScanConfig`에서 패키지를 빼는 것도 같은 보안 회귀다.

### `@ConditionalOnWebApplication(SERVLET)` — 재유입 방어선이므로 제거하지 않는다

**대상**: `backend/api-common-module/src/main/java/com/tastyhouse/apicommon/ratelimit/ApiCommonRateLimitConfig.java`
→ `@ConditionalOnWebApplication(type = SERVLET)`

지금 batch의 runtimeClasspath에는 이 jar 자체가 없다. 따라서 이 조건은 잠재울 대상이 있어서가 아니라,
**재유입**(누군가 이 모듈을 non-servlet 앱의 클래스패스에 다시 올리는 경우)에 대한 방어선으로 둔 것이다.
"batch에 없으니 불필요"라는 이유로 지우지 않는다. 환경 조건이라 일반 `@Configuration`에서도 정확하게 판정된다.
예외 핸들러의 재유입 방어는 조건이 아니라 batch·web `ModuleScanConfig`가 `apicommon.exception`을 스캔하지 않는 것이 담당한다.

### ID 검사 인터셉터의 파라미터 이름 초기화를 지우지 않는다

**대상**: `backend/api-common-module/src/main/java/com/tastyhouse/apicommon/identifier/PositiveIdInterceptor.java`
→ `resolveName(MethodParameter, String)`의 `initParameterNameDiscovery`

Spring은 컨트롤러를 부를 때에야 파라미터 이름을 읽을 준비를 한다. 인터셉터는 그보다 먼저 돌므로, 이 호출이 없으면
그 API의 첫 요청에서 이름이 `null`이다. 이 저장소의 경로 변수는 애노테이션에 이름을 적지 않아 전부 여기에 해당한다.
초기화 뒤에도 이름이 없으면 통과시키지 않고 `IllegalStateException`을 던진다 — 통과시키면 검사가 꺼진 사실을 아무도 모른다.
가드는 `PositiveIdInterceptorTest`의 `rejectsZeroOnFirstRequest`이며, 그 테스트의 전용 엔드포인트를 다른 테스트가 부르지 않는다.

거절할 때는 `MethodArgumentTypeMismatchException`을 던진다. 두 전역 핸들러가 이미 400으로 바꾸는 예외라 `/tags/abc`와
`/tags/0`의 응답 형식이 같아진다. 숫자가 아닌 값은 여기서 거절하지 않고 Spring의 변환 단계에 맡긴다([결정 0142](../AGENTS.md#decision-0142)).

### `RateLimitException`을 에러코드 enum에 다시 결합하지 않는다

**대상**: `backend/api-common-module/src/main/java/com/tastyhouse/apicommon/ratelimit/RateLimitException.java`
→ `DEFAULT_MESSAGE` / 기본 생성자

rate limiting은 domain에 대응 개념이 없는 순수 보안 관심사이므로(모듈 경계 규칙) 이 예외는 domain·application의
에러코드 enum에 결합하지 않는다. HTTP 응답은 `GlobalExceptionHandler`의 `handleRateLimitException`이
`backend/api-common-module/src/main/java/com/tastyhouse/apicommon/exception/ApiErrorCode.java`#`RATE_LIMIT_EXCEEDED`의 code·message로
직접 조립하고, 이 예외의 메시지는 읽지 않는다(wire 값 429 + `RATE_LIMIT_EXCEEDED`는 `application`의 `ErrorCatalogSnapshotTest`가 보증).
이 모듈 클래스패스에 `domain`이 없으므로 domain 에러코드와의 결합은 컴파일 수준에서도 불가능하다.

### 클라이언트 IP는 `getRemoteAddr()`만 쓴다 — `X-Forwarded-For`를 직접 파싱하지 않는다

**대상**:
- `backend/api-common-module/src/main/java/com/tastyhouse/apicommon/ratelimit/RateLimitAspect.java` → `resolveClientIp()`
- `backend/ceo-api/src/main/java/com/tastyhouse/ceoapi/auth/adapter/in/web/AuthApiController.java` → `login`(접속기록 IP)
- `backend/logging-module/src/main/java/com/tastyhouse/logging/ApiLoggingFilter.java` → `doFilterInternal`(`[REQUEST]` 로그 IP)

클라이언트 IP가 필요한 코드는 `request.getRemoteAddr()`만 읽는다. `X-Forwarded-For`(XFF)의 왼쪽 값은 클라이언트가 직접 써 넣을 수 있어, 첫 값을 IP로 쓰면 요청마다 값을 바꿔 IP 키 rate limit(`login`·`signup`·`admin_login`·`ceo_login` 등)을 우회할 수 있다. 판정은 **Tomcat `RemoteIpValve`가 소유한다** — 각 앱 `application.yml`의 `server.forward-headers-strategy: native`가 Valve를 켜고, Valve는 XFF를 **오른쪽부터** 읽으며 신뢰 프록시(기본 `internal-proxies` = 사설·루프백 대역, 추가로 `server.tomcat.remoteip.trusted-proxies: ${TRUSTED_PROXIES:}`)를 건너뛰고 처음 만나는 비신뢰 IP를 `getRemoteAddr()`로 확정한다. AWS ALB(기본 `append` 모드)가 실제 접속 IP를 체인 끝에 덧붙이므로, 위조 값에 닿기 전에 진짜 IP에서 멈춘다([결정 0082](#decision-0082)).

- **요청의 host·scheme으로 절대 URL을 만들지 않는다.** `native` 전략은 `X-Forwarded-Host`·`X-Forwarded-Proto`도 반영하는데, ALB는 클라이언트가 보낸 `X-Forwarded-Host`를 지우지 않아 `getServerName()`이 위조될 수 있다. 절대 URL이 필요하면 설정값을 쓴다(`getServerName`·`ServletUriComponentsBuilder` 사용처 0건).
- **운영 요구사항**: (1) ALB XFF 처리 모드는 `append`(기본값)를 유지한다 — `preserve`면 클라이언트 값만 남고 `remove`면 모든 요청이 ALB IP 하나로 집계된다. (2) ceo Next 서버가 backend를 **공인 ALB 도메인(NAT 경유)**으로 호출하면 Next의 송신 공인 IP를 `TRUSTED_PROXIES`에 정규식으로 넣는다(예: `52\.79\.10\.20`, 여러 개는 `|`). 넣지 않으면 모든 점주 로그인이 그 IP 하나로 집계돼 분당 한도를 공유하고 일괄 차단된다. VPC 내부 경로면 추가 설정이 필요 없다. 또한 ceo Next 서버 자신도 `append` 모드 프록시(ALB) 뒤에 있어야 한다 — Next가 브라우저의 XFF를 그대로 넘기므로(`frontend/ceo/src/api/shared/client.ts` → `getForwardedClientHeaders`), Next가 직접 노출되면 체인이 `위조값, Next사설IP`가 되어 Valve가 사설 IP를 건너뛰고 위조값을 채택한다. (3) 로컬 `backend/.env`에는 넣지 않아도 된다(빈 값 = 추가 신뢰 없음).
- **가드 테스트**: `backend/api-common-module/src/test/java/com/tastyhouse/apicommon/ratelimit/RateLimitAspectTest.java`(위조 XFF가 있어도 키가 `remoteAddr`), `backend/logging-module/src/test/java/com/tastyhouse/logging/ApiLoggingFilterTest.java` → `requestLogUsesRemoteAddrInsteadOfForwardedHeader`, `backend/{web,admin,ceo}-api/src/test/java/com/tastyhouse/{webapi,adminapi,ceoapi}/ServerForwardHeadersYmlTest.java`(설정이 빠지면 키가 ALB IP 하나로 뭉쳐 전원이 차단되므로 yml 값을 단언).

### 스캔 대상 컴포넌트에 `public`을 붙이지 않는다 (package-private 적용)

**대상**: `backend/api-common-module/src/test/java/com/tastyhouse/apicommon/architecture/LayerRulesTest.java` → `scannedComponentsShouldNotBePublic`

`RateLimitAspect`·`ApiCommonRateLimitConfig`·`ApiCommonIdentifierConfig`·`exception/GlobalExceptionHandler`는 package-private이다. 가드는 `@Configuration`·`@Aspect`·`@RestControllerAdvice`의 `public`을 금지한다. **public으로 남는 것**: `ApiResponse`·`PageRequest`·`PaginationResponse`·`RateLimit`·`RateLimitKeyType`·`RateLimitException`·`ProblemDetails` — 3개 api 모듈이 공용 계약으로 import한다. 근거와 전체 범주는 `backend/docs/conventions/code-style.md`의 "접근 제어자 규칙 (내부 구현은 package-private)" 절.

### `ApiErrorCode`는 `application`이 아니라 이 모듈이 소유하고, `AUTH_REQUIRED`·`INVALID_INPUT`은 미러다

**대상**: `backend/api-common-module/src/main/java/com/tastyhouse/apicommon/exception/ApiErrorCode.java` → `RATE_LIMIT_EXCEEDED`(429)·`ACCESS_DENIED`(403)·`AUTH_REQUIRED`(401)·`INVALID_INPUT`(400)

필터·핸들러가 쓰는 에러 상수는 이 모듈의 `ApiErrorCode` enum이다. wire 계약(status·errorCode·message)은 `application`의 `ErrorCatalogSnapshotTest`가 지킨다([결정 0042](../AGENTS.md#decision-0042)).

- **왜 `application`이 아니라 여기인가**: 429·403·401 응답과 요청 본문 검증 실패(400) 응답은 서블릿 필터·`@RestControllerAdvice`가 조립하는 HTTP 표현 계층 계약이고, 어떤 유스케이스도 던지지 않는다. 던지는 가장 안쪽 모듈에 둔다는 분할 규칙에 따라 표현 계층이 소유한다.
- **`ErrorCodeSpec`을 구현하지 않는다**: api 모듈은 `domain`을 볼 수 없다. 대신 `getHttpStatusCode`·`getCode`·`getDefaultMessage` 3개 getter만 같은 이름으로 둔다.
- **`AUTH_REQUIRED`는 `WebErrorCode.AUTH_REQUIRED`의 미러**다(web-application 서비스가 던지는 쪽과 필터가 조립하는 쪽이 같은 값이어야 한다). 두 값의 일치는 `backend/application-core/src/test/java/com/tastyhouse/application/shared/exception/ErrorCatalogConventionTest.java`#`mirroredCodesStayIdentical`이 보증한다 — 한쪽만 고치지 않는다.
- **`INVALID_INPUT`은 `ApplicationErrorCode.INVALID_INPUT`의 미러**다. `@Valid` 요청 본문 검증 실패(`MethodArgumentNotValidException`)를 두 전역 핸들러(이 모듈과 `backend/web-api/src/main/java/com/tastyhouse/webapi/exception/GlobalExceptionHandler.java`)가 400 + `errorCode: INVALID_INPUT`으로 조립한다. Command record가 생성자에서 던지는 `ApplicationException(INVALID_INPUT)`과 클라이언트가 보는 code가 같아야 하므로 값을 맞춘다. 표현 계층은 `domain`(`ErrorCodeSpec`)을 볼 수 없어 `ApplicationErrorCode`를 직접 쓰지 못하므로 미러로 둔다. `detail`은 필드별 검증 메시지이고, 필드 메시지가 비면 이 상수의 기본 메시지를 쓴다. 일치 보증은 같은 `mirroredCodesStayIdentical`이다.
- **대가**: `security-module`이 `JwtAuthenticationEntryPoint`·`JwtAccessDeniedHandler`에서 이 enum을 읽으려고 `api-common-module`을 의존한다(`security-module → api-common-module`). 순환은 없다(`api-common-module → application-core, security-core`).
- 테스트: `backend/api-common-module/src/test/java/com/tastyhouse/apicommon/architecture/LayerRulesTest.java`의 `.because`가 "필터·핸들러 에러 계약 = `ApiErrorCode`, 예외 판정 = `ErrorResponses`"로 이 구조를 서술한다.

## 코드 주석에서 이관된 설계 근거

<!-- 분류 B. 모듈 구조와 그 근거 -->

### `com.tastyhouse.apicommon` 루트를 통째로 스캔하지 않는 이유

**대상**: 각 앱 부트스트랩의 `ModuleScanConfig` → `basePackages`

앱은 이 모듈의 패키지를 골라 스캔한다 — admin·ceo는 `apicommon.exception`·`apicommon.ratelimit`·`apicommon.identifier`, web은 `apicommon.ratelimit`·`apicommon.identifier`.
나머지 공용 자산(`ApiResponse`·`PageRequest` 등)은 **빈이 아니라 타입**이라 등록할 것이 없다.
앱별로 켜고 꺼야 하는 빈만 스캔 목록에 패키지 단위로 올린다.

### `GlobalExceptionHandler` — web-api가 이 핸들러를 쓰지 않는 이유

**대상**: `backend/api-common-module/src/main/java/com/tastyhouse/apicommon/exception/GlobalExceptionHandler.java`
→ 클래스 선언 / `handleUnexpected`

검증 실패 응답의 `errorCode`는 둘 다 `ApiErrorCode.INVALID_INPUT`이고, `detail` 메시지 형식만 다르다 — web-api는 `"필드명: 메시지"`를 `", "`로 join하는 반면 여기서는
메시지만 공백으로 join한다. 이는 우연한 차이가 아니라 **소비자별 응답 계약 차이**이므로 통합하지 않고
web-api가 자체 `com.tastyhouse.webapi.exception.GlobalExceptionHandler`를 유지한다.

**`BusinessException` 전용 처리 메서드는 없다.** `@ExceptionHandler(Exception.class)` 폴백 `handleUnexpected`가 먼저
`ErrorResponses.resolve(e)`를 호출해, 값이 있으면 `warn("BusinessException [{}]: {}")` 후 그 `status`·`code`·`message`로
`ProblemDetail`을 만들고, 값이 없으면 500을 낸다. 권한 거부(`handleAccessDenied`)는 `ApiErrorCode.ACCESS_DENIED`로 조립한다.
외부 연동 실패도 최상위가 `BusinessException`(에러코드는 그 실패를 번역하는 앱 모듈의 `WebErrorCode`·`BatchErrorCode` 등)이므로
같은 경로로 처리된다 — 전용 핸들러가 없는 것은 누락이 아니다([결정 0025](../AGENTS.md#decision-0025)).

전용 메서드를 되살리지 않는다 — 되살리면 이 모듈이 다시 `com.tastyhouse.domain.exception`을 import해야 하고
`shouldNotDependOnDomain`이 실패한다. `resolve`가 `getCause()`를 따라가지 않는 이유(래핑 예외가 500→4xx로
바뀌는 것 방지)와 정적 유틸인 이유는 `backend/application-core/AGENTS.md`의 `ErrorResponses` 항목에 있다.

### `ProblemDetails`가 static 유틸인 이유

**대상**: `backend/api-common-module/src/main/java/com/tastyhouse/apicommon/exception/ProblemDetails.java`
→ 클래스 선언 / `of(int, String, String)`

web-api와 admin·ceo-api는 응답 계약이 달라 전역 핸들러를 각자 유지하지만, **RFC7807 조립 로직만은 두
핸들러에 바이트 단위로 동일하게 복제**돼 있었다. 계약 차이는 메시지를 만드는 쪽에 있고 조립 자체에는
없으므로 이 유틸 하나로 통합했다. `@Component`가 아니라 static 유틸이므로 **컴포넌트 스캔 범위와
무관하다**(web-api는 이 패키지를 스캔하지 않아 여기의 핸들러 빈을 등록하지 않는다).

### `RateLimitCounterPort`를 security-core로 옮긴 이유

**대상**: `backend/security-core/src/main/java/com/tastyhouse/security/ratelimit/RateLimitCounterPort.java`
→ 인터페이스 선언 / `isLimitExceeded(String, int, Duration)`
(소비 지점: `backend/api-common-module/src/main/java/com/tastyhouse/apicommon/ratelimit/RateLimitAspect.java`,
`ApiCommonRateLimitConfig.java` → `rateLimitAspect(RateLimitCounterPort)`)

키 조립(클라이언트 IP·요청 필드 해석) 같은 웹 관심사는 이 표현 모듈에, 카운터 구현만 인프라에 둔다 — 인프라가
`HttpServletRequest`를 해석하면 서블릿 스택까지 끌어오기 때문이다. 그 사이의 **계약**은 `security-core`에 둔다.
계약을 표현 모듈에 두면 아웃바운드 어댑터 `infrastructure:redis`가 포트 인터페이스 **하나** 때문에
`starter-web`·springdoc을 노출하는 표현 모듈을 컴파일 의존하는 수평 간선이 생긴다. 포트 시그니처는
`String`·`int`·`Duration`뿐이라 서블릿·HTTP와 무관하고, 실사용처도 로그인 브루트포스 방어라는 보안
관심사다. 그래서 토큰 저장소 포트 3종(`RefreshTokenRepository`·`BlacklistRepository`·`SocialTempTokenRepository`)과 같은 "계약은 `security-core`, 구현은 `infrastructure:redis`" 구조를 따른다.
이 모듈은 `implementation project(':security-core')`로 포트를 받는다. 상세 근거와 기각한 대안(별도 초소형 모듈·`domain`)은
`security-core/AGENTS.md`의 "rate limit 카운터 계약을 여기 둔 이유"([결정 0023](../security-core/AGENTS.md#decision-0023)).

카운팅 방식은 Fixed Window이고, 카운터를 어디에 저장하는지는 이 계약의 관심사가 아니다.

### `RateLimitAspect`의 책임 경계

**대상**: `backend/api-common-module/src/main/java/com/tastyhouse/apicommon/ratelimit/RateLimitAspect.java`
→ 클래스 선언 / `buildKey` / `resolveFieldValue`

키 조립(클라이언트 IP·요청 필드 해석)은 **HTTP 어댑터 관심사이므로 이 표현 모듈이 소유**하고, 실제
카운팅만 `RateLimitCounterPort` 구현체(인프라)에 위임한다. `keyType=FIELD`의 필드 추출은 리플렉션으로
**레코드 컴포넌트 접근자(`phoneNumber()`) → getter(`getPhoneNumber()`)** 순으로 시도하며, 찾지 못하면
예외 대신 `"unknown"` 식별자로 폴백한다(요청을 막지 않는다).

### `ApiCommonRateLimitConfigTest`가 증명하는 것과 증명하지 못하는 것

**대상**: `backend/api-common-module/src/test/java/com/tastyhouse/apicommon/ratelimit/ApiCommonRateLimitConfigTest.java`
→ `rateLimitAspectRegisteredInServletContext` / `rateLimitAspectAbsentInNonServletContext`

두 테스트는 서블릿 컨텍스트에서 aspect가 등록되고 비-서블릿 컨텍스트에서 등록되지 않는 것을 증명한다.
`ApplicationContextRunner` 기본값이 비-웹 컨텍스트라 batch의 `web-application-type: none`에 해당한다.
핸들러가 web에 뜨지 않는 것은 조건이 아니라 스캔 목록이므로, 그 보증은 각 앱 `ApplicationLayerScanConfigTest`의
`assertScansModulesWithoutFilters`가 맡는다. 이 모듈 `LayerRulesTest`의 클래스 수 하한은 13이다.
이 테스트들은 **단위 수준 근거**일 뿐이고, 실제 회귀 방지는 4개 앱 기동 후의 등록 빈 확인·로그인 rate
limit 실측이 담당한다.

## 결정 경위

이 문서가 소유한 규칙이 **왜 지금 모양이 됐는지**를 결정 단위로 적습니다. 본문은 현재 규칙만 담고, "예전에는 어땠고 왜 바뀌었는가"는 이 절에만 둡니다. 이 절은 항상 문서의 마지막 `##` 절이며, 항목은 번호 순입니다. 작성 규칙은 루트 `CLAUDE.md`의 "규칙 문서 개정 규칙" 절에 있습니다.

<a id="decision-0003"></a>

### 0003. 3개 api 모듈에 똑같이 복제된 플럼빙은 api-common-module이 단독 소유한다

- 상태: 채택
- 결정 커밋: `f15e0b786` (2026-08-02)
- 대체한 결정: —
- 원문: 삭제 전 git 이력의 `docs/adr/0003-api-common-shared-plumbing.md`

#### 맥락

`web-api`·`admin-api`·`ceo-api`는 각자 HTTP 응답 래퍼(`ApiResponse<T>`), 페이징 요청·응답(`PageRequest`·`PaginationResponse<T>`), 파일 업로드 어댑터(`FileService`) 같은 **플럼빙**을 갖고 있었다.

- **플럼빙(plumbing)**: 비즈니스 규칙과 무관하게 요청·응답을 실어 나르는 배관 코드.

전수 diff를 해 보니 이 파일들은 **package 선언 1줄만 다른 완전 복제**였다. 한편 복제를 방치한 결과 세 모듈의 `FileService`는 이미 서로 다르게 갈라져 있었다.

#### 이전 규칙

##### `backend/CLAUDE.md` — 페이징 응답 공용 제네릭 래퍼 규칙 (`PaginationResponse<T>`)

"모듈별로 각각 둠" — `ApiResponse<T>`/`PageRequest`가 모듈별로 중복 배치된 선례를 따라 `PaginationResponse<T>`도 각 모듈에 둔다(`a297ab48b`, 2026-07-17 `PaginationResponse` 통합 당시 관례). reference 구현도 `admin-api`/`web-api` 공통 `common/PaginationResponse.java`였다.

- reference 구현이 가리키던 페이징 조회 메서드는 당시 이름 `NoticeQueryService#getNotices`·`EventService#getEvents`·`OrderService#getOrderList` 등이었다(지금은 admin `NoticeManagementListQueryService#getNotices`, web `NoticeListQueryService#getNoticeList` 등).
- 통합 직후의 "적용 확인" 문구는 `SecurityConfig`(인증 주체·필터체인·인가 정책이 모듈마다 다름)와 `PublicPaths.PATTERNS`(web은 18줄, admin/ceo는 3줄로 공개 경로 목록이 전혀 다름)를 내용이 실제로 다른 정책 파일로 보고 모듈별로 두되, 위치·패키지 이름만 `config/security/`로 통일한다고 적었다.

##### `backend/CLAUDE.md` — api 모듈 공용 플럼빙 소유 규칙 (머리말)

과거 관례는 "모듈별로 각각 둠"이었고 근거는 **모듈 독립성**(소비자별 계약 차이를 보호한다)이었다.

##### `backend/api-common-module/AGENTS.md` — Purpose

과거 루트 CLAUDE.md의 관례는 "모듈별로 각각 둠"이었다.

##### `backend/api-common-module/AGENTS.md` — Subdirectories

- 한때 `src/main/java/com/tastyhouse/apicommon/file/` 행이 있었다 — `FileService`를 "`MultipartFile`을 도메인 `FileUploadCommand`로 바꾸는 얇은 업로드 어댑터(조회·URL 변환 책임 없음)"로 설명했다.
- `src/main/java/com/tastyhouse/apicommon/shop/response/` 행도 있었다 — admin↔ceo 바이트 동일이던 shop 응답 record 3종(`ShopBreakTimeResponse`·`ShopBusinessHourResponse`·`ShopHygieneBadgeResponse`)을 담는다고 적었다. 두 패키지 모두 소스 트리에 없어 행이 삭제됐다.

##### `backend/api-common-module/AGENTS.md` — 스캔 주의

`FileService`는 조건부 등록 전환 대상이 아니라 `@Service` 컴포넌트 스캔으로 등록된다고 적었다 — admin/ceo/web 전부 파일 업로드가 필요해 앱별 차이가 없다는 이유였다.

#### 결정

내용이 **완전히 동일한(= package 선언 줄만 다른)** 비도메인 플럼빙은 복제하지 않고 신설 `api-common-module`(`com.tastyhouse.apicommon`)이 단독 소유한다. 동일함이 확인된 것만 통합한다.

| 항목 | before | after |
|---|---|---|
| `ApiResponse`·`PaginationResponse`·`PageRequest` | 3모듈 각각 | `api-common-module` 단독 |
| `FileService` | 3모듈 각각(드리프트) | `api-common-module`(`apicommon.file`) — 이후 소멸(아래) |
| `GlobalExceptionHandler` | admin·ceo 각각 | `api-common-module`. web-api는 자체 핸들러 유지 || 내용이 다른 정책 파일(`SecurityConfig`·`PublicPaths`·`TokenService`·`AuthService`) | 모듈별 | 모듈별 유지(위치·패키지 이름만 `config/security/`로 통일) |
| 계약이 다른 응답 record(`ShopDetailResponse` 등) | 모듈별 | 모듈별 유지 |

#### 근거

- 관례가 보호하려던 "소비자별 계약 차이"가 전수 diff 결과 실재하지 않았다.
- 계약이 같은 것을 복제하면 한쪽만 고쳐지는 드리프트가 생긴다(`FileService` 선례).
- 이 모듈은 domain 어댑터가 아니라 presentation 공유 유틸이므로 `security-module` 선례대로 `implementation`으로 노출하고 `bootJar`를 끈다.

#### 결과·감수한 손실

- 통합 파일은 원본 대비 package 선언 외 차이가 0줄이라 Swagger 스키마와 HTTP 응답 계약은 바뀌지 않았다(커밋 메시지).
- `FileService`는 이후 계층 재배치로 소멸했다 — 표현 모듈이 `@Transactional` 경계를 갖는 것이 문제여서 application 유스케이스(처음에는 `application`의 `FileUpload*CommandService`, 지금은 앱 모듈의 `MemberFileUploadService`·`FileManagementUploadService`·`FileOwnerUploadService`)로 내려갔고 `apicommon.file` 패키지는 없다.
- 커밋은 admin↔ceo 바이트 동일이던 shop 응답 3종(`ShopBreakTimeResponse`·`ShopBusinessHourResponse`·`ShopHygieneBadgeResponse`)도 통합 대상으로 적었으나, 챕터 09에서 확인한 결과 세 record는 `api-common-module`에 존재한 적이 없고 admin·ceo가 각자 소유한다(문서 드리프트 — admin은 챕터 06, ceo는 챕터 09로 각 api 모듈의 `adapter/in/web/response/`에 있다). 필드가 같은 것은 중복이 아니라 우연히 일치한 앱별 응답 계약이다.
- `backend/docs/conventions/modules.md`의 "통합된 것" 표는 `ProblemDetails`(`apicommon.exception`)도 적었다 — web-api 핸들러와 공용 핸들러의 `problemDetail(...)` private 헬퍼가 바이트 동일 복제라, web-api도 이것만은 공유한다.
- web-api와 공용 `GlobalExceptionHandler`의 충돌 해소 방식은 스캔 범위 → 조건부 `@Bean`([결정 0017](../AGENTS.md#decision-0017)) → 다시 스캔 범위([결정 0038](../AGENTS.md#decision-0038))로 바뀌었다.

<a id="decision-0082"></a>

### 0082. 클라이언트 IP 판정을 Tomcat RemoteIpValve에 맡긴다

- 상태: 채택
- 결정 커밋: `eaf0480c7` (2026-12-15)
- 대체한 결정: —

#### 맥락

보안 점검 지적 M-10. `X-Forwarded-For` 첫 값을 클라이언트 IP로 쓰면 요청마다 헤더 값을 바꿔 IP 키 rate limit(web `login`·`signup`·소셜 로그인·`password_reset_request`·`search:*`, admin `admin_login`, ceo `ceo_login`)을 전부 우회할 수 있었다. ceo 로그인 접속기록 IP와 `[REQUEST]` 로그 IP도 같은 방식으로 위조됐다. 운영 앞단은 AWS ALB 하나(기본 `append` 모드)다.

#### 이전 규칙

`ClientIpResolver.resolve`(`api-common-module`)와 그 사본 `ApiLoggingFilter#resolveClientIp`(`logging-module`)가 XFF 첫 값을 우선하고, 없으면 `getRemoteAddr()`를 썼다. 두 모듈의 의존 방향 때문에 중복을 의도적으로 유지했다.

#### 결정

| 항목 | before | after |
|---|---|---|
| IP 판정 주체 | 앱 코드(`ClientIpResolver`·`ApiLoggingFilter#resolveClientIp`) | Tomcat `RemoteIpValve`(`server.forward-headers-strategy: native`) |
| 앱 코드가 읽는 값 | XFF 첫 값, 없으면 `getRemoteAddr()` | `getRemoteAddr()`만 |
| 추가 신뢰 프록시 | 없음 | `server.tomcat.remoteip.trusted-proxies: ${TRUSTED_PROXIES:}`(기본 빈 값) |
| `ClientIpResolver` | `api-common-module` 공용 타입 | 삭제 |

#### 근거

ALB `append` 모드는 실제 접속 IP를 체인 **오른쪽 끝**에 붙이고, ALB 노드는 VPC 사설 대역이라 Spring Boot 기본 `internal-proxies`가 그대로 신뢰한다. Valve가 오른쪽부터 신뢰 프록시를 건너뛰므로 왼쪽의 위조 값에 닿지 않는다. 판정을 컨테이너 한 곳에 두면 앱 코드의 사본 두 벌이 사라져 중복 유지 근거도 함께 소멸한다.

#### 결과·감수한 손실

- ceo Next 서버가 backend를 공인 ALB 도메인으로 호출하는 배포라면 Next의 송신 공인 IP를 `TRUSTED_PROXIES`에 넣어야 한다. 빠뜨리면 모든 점주 로그인이 그 IP 하나로 집계돼 일괄 차단된다.
- admin Next 서버는 XFF를 전달하지 않으므로 admin 로그인 rate limit 키는 변경 전후 모두 Next 서버 IP 하나다(회귀 아님, 후속 과제).
- `native` 전략이 `X-Forwarded-Host`·`X-Forwarded-Proto`도 반영하므로 `getServerName()`이 위조될 수 있다 — 요청 host로 절대 URL을 만들지 않는 봉인을 함께 둔다.
