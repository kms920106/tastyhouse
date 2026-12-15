# logging-module

`web-api`/`admin-api`/`ceo-api`/`batch-module` 네 실행 모듈이 공통으로 쓰는 **횡단 관심사(cross-cutting concern) 제공 모듈**. API 요청/응답 메타 로깅, 컨트롤러 진입 시 인증 사용자·요청 바디 로깅, 로그 출력 전 민감 필드 마스킹을 담당한다. `infrastructure:{restclient,firebase,aws-s3,aws-ses,aws-sns,kakao-oauth,naver-oauth,apple-oauth,facebook-oauth,pg,tosspayments,mail,javamail,sms,solapi,bbq,admdongkor}`이 OAuth/결제/파일 등 외부 연동 어댑터를, `infrastructure:jpa`가 persistence·조회 어댑터를 캡슐화하는 것과 같은 원리로, 로깅 관련 구현체를 domain/presentation 밖으로 분리해 각 실행 모듈이 로깅 코드를 중복 작성하지 않도록 한다.

## 패키지 구조

```
com.tastyhouse.logging/
├── ApiLoggingFilter.java       OncePerRequestFilter — requestId(MDC)/Method/Path/IP/상태코드/처리시간 로깅, DEBUG 레벨에서 **마스킹된** JSON 바디 로깅(비 JSON·64KB 초과는 생략)
├── ApiLoggingAspect.java       @Around(@RestController 전체) — 인증 사용자(username)·@RequestBody 인자 로깅
└── SensitiveFieldMasker.java   비밀번호·토큰·인증코드·카드정보·연락처 등 민감 필드를 마스킹 처리하는 유틸 컴포넌트
```

- `ApiLoggingFilter`는 `@Order(Ordered.HIGHEST_PRECEDENCE)`로 필터 체인 최상단에서 동작하며, `requestId`를 MDC에 등록해 같은 요청에서 발생하는 모든 로그(p6spy 포함)에 자동으로 첨부되게 한다.
- `ApiLoggingAspect`는 `@RestController`가 붙은 모든 클래스에 AOP로 적용되며, Filter 레이어에서 처리되는 401/403 등은 컨트롤러에 도달하지 않으므로 별도 로깅되지 않는다.
- **`ApiLoggingAspect`가 `SensitiveFieldMasker`를 생성자 주입받아, `[BODY]` 로그의 요청 바디를 `mask(...)`로 변환한 문자열로 출력한다.** 민감 필드는 `***`로 바뀐다([결정 0029](../AGENTS.md#decision-0029)·[결정 0080](../AGENTS.md#decision-0080)). 민감 판정(`isSensitive`)은 두 규칙 중 하나라도 맞으면 참이다.
  - 접미사 규칙: 필드명을 `toLowerCase(Locale.ROOT)`한 값이 `password`·`passwordconfirm`·`token`·`phone`·`phonenumber`·`email`·`accountnumber` 중 하나로 끝난다(`refreshToken`·`ordererPhone`·`reserverEmail`·`virtualAccountNumber` 등).
  - 정확 일치 집합: `verificationCode`·`cardNumber`·`cvv`·`privateKey`·`secret`·`paymentKey`·`code`.
  - `tokenType`·`emailVerified`·`username`처럼 접미사가 다른 이름은 마스킹하지 않는다. 이름(`ordererName` 등)도 대상이 아니다.
  - 응답 안의 분류용 `code` 필드도 `***`가 되는 과잉 마스킹은 감수한다(보안상 안전한 방향).
  - `[BODY]` 로그 형식은 마스킹된 JSON이다 — 예: `{"username":"a","password":"***"}`.
  - 배열 원소도 재귀해 마스킹한다.
  - 직렬화에 실패하면 요청은 막지 않고 바디 자리에 `[직렬화 실패]`를 남긴다(로깅이 요청을 막지 않는다는 불변).
- **`ApiLoggingFilter`는 `SensitiveFieldMasker.maskJson(String)`으로 JSON 문자열 본문을 마스킹한다.** 파싱에 실패하면 원문 대신 `[마스킹 실패: 본문 생략]`을 돌려주고 예외를 던지지 않는다. 실패 DEBUG 로그에는 예외 타입 이름만 남긴다 — Jackson 예외 메시지에 원문 토큰이 들어 있기 때문이다.
  - 필드명 기반 판정이라 최상위가 JSON 스칼라인 본문이나 문자열 값 안에 들어 있는 JSON은 마스킹하지 못한다.

  마스킹 규칙은 `logging-module/src/test/java/com/tastyhouse/logging/SensitiveFieldMaskerTest.java`가 검사한다. 신규 민감 필드가 접미사 규칙으로 포괄되면 수정이 필요 없고, 포괄되지 않으면 정확 일치 집합과 `SensitiveFieldMaskerTest`를 함께 고친다.

## 왜 `web`/`aop`/`security` starter를 `api`로 노출하는가

`build.gradle`은 아래처럼 세 starter를 `api`(전이 의존)로 노출한다:

```gradle
dependencies {
    api 'org.springframework.boot:spring-boot-starter-web'
    api 'org.springframework.boot:spring-boot-starter-aop'
    api 'org.springframework.boot:spring-boot-starter-security'
}
```

이 모듈의 클래스들(`OncePerRequestFilter`, `@Aspect`, `SecurityContextHolder`)이 `web`/`aop`/`security`를 직접 사용하므로, 그 의존성을 `api`로 선언하면 **이 모듈을 `implementation`으로 의존하는 소비 모듈(`web-api`/`admin-api`/`ceo-api`/`batch-module`)이 같은 starter를 각자 별도로 선언하지 않아도** 전이적으로 클래스패스에 올라온다. 즉 "로깅 관련 기능에 필요한 프레임워크 의존을 이 모듈 하나로 대표한다"는 설계다. 실제로 `admin-api/build.gradle`은 `spring-boot-starter-aop`를 명시적으로도 갖고 있는데, 이는 이 모듈의 `api` 노출과 별개로 admin-api 자체 AOP 코드(예: `ratelimit/RateLimitAspect`)가 직접 선언한 것이다 — 소비 모듈이 이 모듈의 `api` 노출에만 의존하지 않고 자기 필요에 따라 동일 starter를 중복 선언하는 것 자체는 금지되지 않는다.

## 규칙

- **패키지 루트는 `com.tastyhouse.logging`** — 4앱 부트스트랩의 중첩 `ModuleScanConfig`가 이 패키지를 문자열로 스캔해 `ApiLoggingFilter`/`ApiLoggingAspect`를 빈으로 등록한다. 이 모듈에는 설정 클래스가 없다. 앱은 `runtimeOnly` 의존 선언 + `ModuleScanConfig`의 `"com.tastyhouse.logging"` 한 항목으로 이 모듈을 쓴다(4앱 전부 — batch-module도 의도된 동작). 문자열이라 `runtimeOnly`가 유지된다.
- **실행 가능한 애플리케이션이 아니다**: `bootJar`는 비활성화하고 일반 `jar`만 생성한다(`domain`/`infrastructure:persistence`/`infrastructure:restclient`를 비롯한 외부 연동 모듈 7개/`security-module`과 동일한 라이브러리 모듈 패턴).
- **바디 로깅은 기본으로 꺼져 있다** — `com.tastyhouse.logging` 레벨이 `DEBUG`일 때만 요청/응답 바디가 로깅되는데, `application-logging.yml`의 기본값이 `${API_BODY_LOG_LEVEL:INFO}`다. 로컬 개발자만 `backend/.env`에 `API_BODY_LOG_LEVEL=DEBUG`를 넣어 켠다(opt-in, 재빌드 없이 재기동만 하면 된다). 켜도 필터가 `maskJson`을 거쳐 마스킹된 본문만 찍는다.
- **신규 민감 필드: 접미사 규칙으로 포괄되면 수정 불필요, 아니면 정확 일치 집합과 `SensitiveFieldMaskerTest`를 함께 수정**한다. `ApiLoggingAspect`의 `[BODY]`와 `ApiLoggingFilter`의 바디 로그가 같은 판정을 쓰므로 즉시 반영된다.
- **`domain` 의존 없음**: 이 모듈은 순수 횡단 관심사(로깅/필터/AOP)만 다루며 도메인 모델이나 application 서비스에 의존하지 않는다(사내 모듈 의존이 0인 유일한 모듈).

## 로깅 설정 소유 (`application-logging.yml`)

이 모듈은 로깅 관련 **코드**뿐 아니라 **설정**도 소유한다. 과거 `web-api`/`admin-api`/`ceo-api` 3개 실행 모듈의 `application.yml`에 동일하게 복제돼 있던 `logging:` 블록(콘솔 패턴·root 레벨·`com.tastyhouse.logging` 레벨)과 각 모듈 `src/main/resources/spy.properties`(p6spy SQL 로그 포맷)를 이 모듈의 `src/main/resources/application-logging.yml` 하나로 통합했다. 이는 `security-module`이 `application-security.yml`을, `infrastructure-module`이 `application-persistence.yml`(과거 `core-module`의 `application-core.yml`이었다가 이동)을 소유하고 실행 모듈이 `spring.config.import`로 로딩하는 기존 컨벤션(루트 CLAUDE.md "모듈 경계 규칙 — 설정값도 같은 패턴")의 반복 적용이다.

- **소유 항목**: 콘솔 로그 패턴(`requestId` MDC 포함), `root: INFO`, `com.tastyhouse.logging: ${API_BODY_LOG_LEVEL:INFO}`, p6spy 로그 포맷(`decorator.datasource.p6spy.log-format: "${P6SPY_LOG_FORMAT:%(executionTime)ms | %(effectiveSqlSingleLine)}"`).
- **spy.properties 폐지**: 과거 `appender=Slf4JLogger`/`logMessageFormat=CustomLineFormat`/`customLogMessageFormat=%(sql)` 4줄을 `p6spy-spring-boot-starter`의 `decorator.datasource.p6spy.log-format` 프로퍼티로 흡수했다(appender는 starter 기본값이 Slf4JLogger라 생략, dateformat은 `%(currentTime)`을 쓰지 않는 현재 포맷에서 미사용). 기본 포맷은 실행 시간(ms)과 드라이버에 넘긴 원본 SQL(`%(effectiveSqlSingleLine)`, `?` 자리에 바인딩 값이 남지 않음)이다. 바인딩 값이 치환된 SQL(`%(sql)`)은 로컬 DB에서만 `backend/.env`의 `P6SPY_LOG_FORMAT=%(sql)`로 opt-in한다. Hibernate 쪽 바인딩 로그는 `application-jpa.yml`의 `org.hibernate.orm.jdbc.bind: OFF`가 막는다.
- **로딩 방법**: 실행 모듈 `application.yml`의 `spring.config.import`에 `classpath:application-logging.yml`을 추가한다(현재 web/admin/ceo-api 적용). `application-persistence.yml`이 import하는 `application-jpa.yml`(`org.hibernate.SQL`·`org.hibernate.orm.jdbc.bind`)도 `logging.level`을 갖지만 키가 서로 달라 병합되므로 import 순서와 무관하다. `p6spy` 로거(SQL 로그)는 별도 레벨 없이 `root: INFO`를 상속한다(persistence의 `logging.level.p6spy: INFO`는 root와 같은 값이라 삭제했다).
- **batch-module은 대상 아님**: batch는 HTTP 요청이 없어 requestId 패턴·p6spy가 불필요하므로 `application-logging.yml`을 import하지 않고 자체 `logging:` 블록을 유지한다. 다만 `logging-module`을 의존하면 아래 p6spy `api` 노출이 전이되므로, `batch-module/build.gradle`은 `implementation(project(':logging-module')) { exclude ... p6spy-spring-boot-starter }`로 전이를 차단해 기존(SQL 로그 없음) 동작을 보존한다.

## Dependencies

### Internal
- 의존 없음 — 다른 사내 모듈을 참조하지 않는다.

### External
- `spring-boot-starter-web` (api) — `OncePerRequestFilter`, `ContentCachingRequestWrapper`/`ContentCachingResponseWrapper`, 전이적으로 Jackson(`ObjectMapper`/`JsonNode`)도 포함해 `SensitiveFieldMasker`의 JSON 트리 마스킹에 쓰인다(별도 Jackson 의존 선언 없음)
- `spring-boot-starter-aop` (api) — `@Aspect`/`@Around`/`@Before`
- `spring-boot-starter-security` (api) — `SecurityContextHolder`/`Authentication`
- `p6spy-spring-boot-starter` 1.12.1 (api) — datasource 데코레이션으로 SQL 로깅. 소비 모듈(web/admin/ceo-api)이 별도 선언하지 않도록 `api`로 노출하며, SQL 로그 포맷은 `application-logging.yml`이 소유한다. (batch-module은 `exclude`로 전이 차단 — 위 "로깅 설정 소유" 참고)

## 봉인·가드 목록

<!-- 분류 A. 코드 변경을 금지·제약하는 항목. 역참조 앵커 필수 -->

### `ApiLoggingFilter` — `copyBodyToResponse()`를 제거하지 않는다

**대상**: `backend/logging-module/src/main/java/com/tastyhouse/logging/ApiLoggingFilter.java`
→ `doFilterInternal`의 `finally` 블록

`ContentCachingResponseWrapper`는 응답 본문을 내부에 캐싱하므로, **실제 클라이언트에게 응답을
전달하려면 반드시 `wrappedResponse.copyBodyToResponse()`를 호출해야 한다.** 이 줄을 지우면 모든 응답
본문이 빈 채로 나가며, 상태 코드는 정상이라 원인 추적이 어렵다.

### `ApiLoggingAspect`의 `SensitiveFieldMasker` 배선을 되돌리지 않는다

**대상**: `backend/logging-module/src/main/java/com/tastyhouse/logging/ApiLoggingAspect.java`
→ 생성자 · `logControllerExecution`의 `sensitiveFieldMasker::mask`

`[BODY]` 로그에 요청 바디를 원본 객체로 넘기면 record `toString()`이 비밀번호·토큰을 그대로 찍는다. 로그 형식을 예전처럼 보이게 하려고 마스킹을 빼지 않는다. 과거 이 자리의 봉인 대상이던 `SensitiveFieldMasker`의 `@SuppressWarnings("unused")`는 배선과 함께 삭제됐다.

### `ApiLoggingFilter`의 바디 로그는 `SensitiveFieldMasker.maskJson`을 거친다

**대상**: `backend/logging-module/src/main/java/com/tastyhouse/logging/ApiLoggingFilter.java`
→ 생성자 · `formatBody`

요청·응답 바디를 원문으로 찍지 않는다. 순서는 **Content-Type 판정 → 64KB 판정 → `maskJson` → truncate**이고, 마스킹 → truncate 순서를 지킨다(truncate를 먼저 하면 잘린 JSON이 파싱되지 않아 전부 "마스킹 실패"가 된다). 비 JSON 본문은 생략한다. `ApiLoggingFilterTest`가 이를 검사한다([결정 0080](../AGENTS.md#decision-0080)).

### 기본 로그 레벨과 p6spy 포맷을 위험한 쪽으로 되돌리지 않는다

**대상**: `backend/logging-module/src/main/resources/application-logging.yml`
→ `logging.level.com.tastyhouse.logging` · `decorator.datasource.p6spy.log-format`

기본값을 `DEBUG`나 `%(sql)`로 바꾸지 않는다. 로컬 편의는 `.env` opt-in으로 해결한다. `ApplicationLoggingYmlTest`가 이를 검사한다.

### 최상위 클래스에 `public`을 붙이지 않는다 (package-private 적용)

**대상**: `backend/logging-module/src/test/java/com/tastyhouse/logging/architecture/VisibilityRulesTest.java` → `topLevelClassesShouldNotBePublic`

`SensitiveFieldMasker`·`ApiLoggingAspect`·`ApiLoggingFilter`를 package-private으로 좁혔다. 앱 `ModuleScanConfig`의 문자열 스캔으로만 등록되고 다른 모듈이 이름으로 부르지 않는다. 이 가드를 위해 이 모듈 `build.gradle`에 `testImplementation 'com.tngtech.archunit:archunit-junit5:1.2.1'`을 추가했다(이 모듈의 첫 ArchUnit 테스트). 근거와 전체 범주는 `backend/docs/conventions/code-style.md`의 "접근 제어자 규칙 (내부 구현은 package-private)" 절.

## 코드 주석에서 이관된 설계 근거

<!-- 분류 B. 모듈 구조와 그 근거 -->

### `ApiLoggingAspect`의 적용 범위 — 컨트롤러에 도달한 요청만

**대상**: `backend/logging-module/src/main/java/com/tastyhouse/logging/ApiLoggingAspect.java`
→ 클래스 선언 / `logControllerExecution` / `resolveAuthenticatedUser`

`@Around("within(@RestController *)")`이므로 **필터 레이어에서 처리되는 401/403 등은 별도 로깅되지
않는다** — 컨트롤러까지 도달한 요청에 대해서만 동작한다. 인증 사용자는 `SecurityContextHolder`에서
꺼내며, 인증되지 않은 요청은 `"anonymous"`로 기록한다(그리고 바디가 없으면 `[BODY]` 줄 자체를 남기지
않는다). `@RequestBody` 인자 추출이 실패해도 DEBUG 로그만 남기고 요청은 그대로 진행한다 — **로깅이
요청을 막지 않는다**는 것이 이 클래스의 불변이다.

### `ApiLoggingFilter`가 로깅하는 것과 그 레벨 정책

**대상**: `backend/logging-module/src/main/java/com/tastyhouse/logging/ApiLoggingFilter.java`
→ 클래스 선언 / `MAX_BODY_LOG_SIZE` / `MAX_MASKABLE_BYTES` / `formatBody` / `isJson` / `logResponse`

로깅 항목은 requestId·Method·Path·Client IP·Status Code·처리 시간(ms)이다. `requestId`는 MDC에 등록되어
같은 요청에서 발생하는 모든 로그(p6spy 포함)에 자동 첨부된다. 바디 로깅은 DEBUG 레벨에서만 켜지고
기본값은 `INFO`다(위 "규칙" 절). 바디는 다음 순서로 처리한다.

1. Content-Type 판정: `MediaType.parseMediaType`으로 파싱해 `application/json` 호환이거나 subtype이 `+json`으로 끝나야 JSON이다. null·파싱 실패·와일드카드(`*/*`, `application/*`)는 비 JSON이다(`isCompatibleWith`가 와일드카드에 참을 돌려주기 때문). 실제 헤더가 `application/json;charset=UTF-8` 형태라 문자열 비교를 쓰지 않는다.
2. 크기 판정: `MAX_MASKABLE_BYTES`(64KB)를 넘으면 파싱 비용을 막기 위해 생략한다.
3. `SensitiveFieldMasker.maskJson`으로 마스킹한다.
4. `MAX_BODY_LOG_SIZE`(2048자)를 넘으면 truncate한다.

비 JSON(멀티파트 바이너리 포함)과 64KB 초과 본문은 `<omitted: {contentType}, {n} bytes>`로만 남긴다. 요청 쪽(`logRequestBody`)은 **Content-Type 판정을 캐시 확인보다 먼저** 한다. `ContentCachingRequestWrapper`는 애플리케이션이 `getInputStream()`/`getReader()`로 읽은 바이트만 캐시하는데, 실제 Tomcat에서 multipart는 `StandardServletMultipartResolver`가 `getParts()`로 파싱해 래퍼를 거치지 않으므로 캐시가 비어 있다. 그래서 비 JSON 요청의 `{n}`은 캐시 길이가 0이면 `getContentLengthLong()`으로 채우고, 둘 다 0 이하(바디 없는 GET, 길이를 모르는 chunked 요청)면 라인을 남기지 않는다. JSON 요청은 캐시가 비면 지금처럼 생략한다. `ApiLoggingFilterTest.omitsMultipartBody`는 체인이 InputStream을 읽지 않는 `nonConsumingChain`으로 이 경로를 재현한다. 응답 로그 레벨은 상태 코드로 갈린다 — 500 이상
`error`, 400 이상 `warn`, 그 외 `info`.

### `resolveClientIp` 중복은 의도적이다

**대상**: `backend/logging-module/src/main/java/com/tastyhouse/logging/ApiLoggingFilter.java`
→ `resolveClientIp(HttpServletRequest)`
(대응 사본: `backend/api-common-module/src/main/java/com/tastyhouse/apicommon/common/ClientIpResolver.java` → `resolve`)

프록시·로드밸런서 뒤에서는 `getRemoteAddr()`가 프록시의 IP를 돌려주므로 `X-Forwarded-For`의 첫
값(원 클라이언트)을 우선한다. `api-common-module`의 `ClientIpResolver`와 **로직이 같지만 통합하지
않는다** — 이 모듈은 `api-common-module`을 의존하지 않고, 의존을 추가하면 방향이 뒤집힌다(로깅은 api
계층 아래에 있는 횡단 관심사다). 중복을 감수하는 쪽이 의도된 선택이다.

### 이 모듈을 특정 앱에서 끄는 방법

**대상**: 각 앱 부트스트랩(`WebApiApplication`·`AdminApiApplication`·`CeoApiApplication`·`BatchApplication`) → 중첩 `ModuleScanConfig`

그 앱 부트스트랩의 중첩 `ModuleScanConfig`에서 `"com.tastyhouse.logging"`을 빼고, 그 앱 `ApplicationLayerScanConfigTest`의 기대 목록도 함께 고친다. 이 모듈에는 자기 등록 설정이 없으므로 `spring.autoconfigure.exclude`로는 끌 수 없다.

<!-- MANUAL: -->
