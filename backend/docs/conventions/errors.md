# backend 컨벤션 — 예외·에러코드

> 다루는 범위: 에러코드 카탈로그 소유, 예외 계층.
> 이 문서는 [`backend/CLAUDE.md`](../../CLAUDE.md)의 라우팅 표에서 연결되는 상세판입니다. 다른 주제의 규칙은 같은 폴더의 다른 문서에 있습니다.

## 예외·에러코드 소유 규칙 (`ErrorCodeSpec` 공통 계약 + `BusinessException` 단일 계층)

제목은 다른 문서가 이 앵커를 링크하므로 남겨 둔 이름이다. **에러코드와 예외는 그것을 던지는 가장 안쪽 모듈이 소유하고, 모든 예외는 abstract `BusinessException`의 하위 타입이다.** 작업 스펙은 `docs/tasks/exception-split/backend.md`.

### 현재 규칙 — 에러코드·예외는 소유 모듈별로 나뉜다

**HTTP 응답으로 나가는 모든 에러는 `ErrorCodeSpec`을 구현한 에러코드를 담은 `BusinessException`의 하위 타입으로 표현한다.** 에러코드를 한 카탈로그에 모으지 않는다 — 그러면 domain 모듈이 도메인 불변식이 아닌 유스케이스 실패(조회 실패·인가·중복)와 앱 하나만 쓰는 코드까지 소유하게 되어 변경 이유가 다른 것이 한 파일에 모이고, 앱 모듈의 "다른 앱 것을 쓰면 컴파일 에러" 게이트가 에러코드에만 적용되지 않는다([결정 0042](../../AGENTS.md#decision-0042)).

| 항목 | 현재 |
|---|---|
| domain 에러코드 | `domain.exception.DomainErrorCode` 160개 |
| core 에러코드 | `application.shared.exception.ApplicationErrorCode` 109개 |
| 앱 에러코드 | 같은 패키지(split package) `WebErrorCode` 89 · `AdminErrorCode` 15 · `CeoErrorCode` 60 · `BatchErrorCode` 1 — 각 `{앱}-application` 모듈 |
| api 에러코드 | `apicommon.exception.ApiErrorCode`(`RATE_LIMIT_EXCEEDED`·`ACCESS_DENIED`·`AUTH_REQUIRED`·`INVALID_INPUT`) |
| infrastructure 에러코드 | 없음 — 벤더 어댑터는 실패를 결과 record로 돌려주고 application이 번역한다 |
| application 코드 계약 | `application.shared.exception.ApplicationErrorCodeSpec extends ErrorCodeSpec` — application 계층 enum 5개가 구현 |
| 기반 예외 | `abstract BusinessException`(protected 생성자 3개, `getErrorCode(): ErrorCodeSpec`) |
| domain 예외 | `domain.exception.DomainException` — `DomainErrorCode`만 받는다 |
| application 예외 | `application.shared.exception.ApplicationException` — `ApplicationErrorCodeSpec`만 받는다 |
| `ResourceNotFoundException` | `application.shared.exception`, `extends ApplicationException` |
| wire 계약(status·`errorCode`·message) | `ErrorCatalogSnapshotTest`가 스냅샷 436행과 전수 비교 |

- **배치 규칙**: 코드는 그것을 던지는 **가장 안쪽 모듈**에 둔다.
  - domain이 던지면 `DomainErrorCode`. application이 함께 던져도 여기다(22개).
  - core `application`이 던지거나 앱 모듈 2개 이상이 던지면 `ApplicationErrorCode`.
  - 앱 하나만 던지면 그 앱의 `{Web,Admin,Ceo,Batch}ErrorCode`.
  - `*LoadPort`의 default `load…`가 던지는 `*_NOT_FOUND`는 core가 던지므로 `ApplicationErrorCode`가 소유한다(앱 하나만 쓰더라도). 다른 앱의 사용은 컴파일러 대신 `MovedErrorCodeOwnershipRulesTest`가 막는다 → [필수 조회 규칙](ports-cqrs.md#필수-조회-규칙-loadport의-default-load가-404-번역을-소유한다)
  - 두 번째 앱이 필요해지면 core로 올린다. 그 상수의 한정자는 전부 바뀐다(`WebErrorCode.X` → `ApplicationErrorCode.X`).
  - 잘못 두면 대개 컴파일 에러로 드러난다(앱 모듈은 서로를, domain은 application을 볼 수 없다).
- **throw 규칙**: domain 코드는 `new DomainException(DomainErrorCode.X)`, 나머지는 `new ApplicationException(...)` 또는 `ResourceNotFoundException`으로 던진다. application이 domain 코드를 던질 때도 `DomainException`을 쓴다. `BusinessException`은 abstract라 직접 `new` 할 수 없다.
- **코드를 파라미터로 받는 메서드**:
  - 넘어오는 enum이 하나면 그 enum 타입으로 받는다(예: `application-core/src/main/java/com/tastyhouse/application/order/service/OrderTransitionService.java` → `loadOwnedBy`).
  - application 계층 enum끼리 섞이면 `ApplicationErrorCodeSpec`으로 받는다(예: `ceo-application/.../product/service/ProductSortService.java` → `requireSameSet`).
  - domain·application 코드가 섞이면 오버로드로 나눈다.
  - **throw 경로에서 `ErrorCodeSpec`으로 넓히지 않는다** — 넓히면 계층 간 오용을 타입이 막지 못한다.
- **봉인 예외 1건 — 실패를 담아 나르는 값 객체**: throw하지 않고 응답으로 변환되는 record는 `ErrorCodeSpec` 컴포넌트를 쓸 수 있다. 지금은 `ceo-application/src/main/java/com/tastyhouse/application/product/service/ProductAvailabilityFailure.java` 하나다. domain·core·ceo 코드를 함께 싣기 때문이며, ceo만 생산·소비한다.
- **왜 계층별 예외 타입이 "빈 서브클래스"가 아닌가**: `DomainException`과 `ApplicationException`은 **받는 코드 타입이 다르다**. 그래서 "도메인이 앱 코드를 던짐", "web 서비스가 ceo 코드를 던짐"이 컴파일 에러가 된다. 생성자를 위임만 하고 받는 타입이 같은 서브클래스는 타입이 막아 주는 것이 없으므로 만들지 않는다(아래 세부 규칙).
- **HTTP status를 enum의 `int`로 유지한다(의도적 이탈)**: 엄격한 클린 아키텍처에서는 status 매핑을 inbound adapter가 갖는다. 그러려면 코드 enum을 클래스패스에 두지 않은 api 모듈에 매핑 436개를 두어야 한다. `int`라 프레임워크-프리이고 wire 계약 보존이 우선이라 유지한다.
- **`ApiErrorCode`가 `api-common-module`에 있는 이유**: 필터·핸들러 단계의 에러 계약(rate limit·인증·인가)은 표현 계층의 것이다. `application.shared.error`에 두면 Gradle 변경이 없지만, application이 HTTP 계약을 소유하는 상태(`ErrorContracts`)가 그대로 남는다. 대가로 `security-module` → `api-common-module` 간선이 생겼다(순환 없음). `ApiErrorCode`는 `ErrorCodeSpec`을 구현하지 않는다 — api 모듈은 domain을 볼 수 없다.
- **`AUTH_REQUIRED`·`INVALID_INPUT`은 봉인된 미러다**: `AUTH_REQUIRED`는 필터 단계(`ApiErrorCode`)와 web 유스케이스(`WebErrorCode`)가, `INVALID_INPUT`은 `@Valid` 검증 실패를 조립하는 전역 핸들러(`ApiErrorCode`)와 Command record·서비스(`ApplicationErrorCode`)가 같은 code를 낸다. 두 상수의 status·code·message 일치는 `ErrorCatalogConventionTest#mirroredCodesStayIdentical`이 지킨다.
- **enum 이름은 소유 모듈명을 따른다**(`AdminErrorCode`·`CeoErrorCode`). 헥사고날에서 컴포넌트는 "누가 쓰나"가 아니라 "누가 소유하나"로 이름 짓기 때문이다. 아래 [admin 전용 네이밍 규칙](code-style.md#admin-전용-네이밍-규칙-메서드타입명에-admin-flavor-admin-접두접미중간어-금지)의 예외로 등재돼 있다.
- **가드**:
  - `application-core/src/test/java/com/tastyhouse/application/shared/exception/ErrorCatalogConventionTest` — 카탈로그 7개 전체가 대상이다. code 전역 유일(봉인 미러 2건), 상수명=code(봉인 6건), `*_NOT_FOUND`→404(봉인 4건), status 4xx·5xx, 메시지 비공백, 계층 계약 구현을 검사하고, 봉인 낡음도 검출한다.
  - `…/shared/exception/ErrorCatalogSnapshotTest` — 카탈로그 7개의 `(code, status, message)` 합집합이 `application-core/src/test/resources/error-catalog-before.tsv`에서 삭제 23개를 뺀 436행과 같은지 검사한다. 분할 이후 추가하는 신규 에러코드는 tsv에 행을 추가하고 `hasSize`를 함께 올린다(절차는 `application-core/AGENTS.md`의 `ErrorCatalogSnapshotTest` 항목).
  - `…/shared/error/ErrorResponsesTest` — `resolve`의 의미를 검사한다.
  - 이 테스트들 때문에 `application-core/build.gradle`이 `testImplementation project(':api-common-module')`를 가진다.

### 에러코드·예외 세부 규칙

**외부 연동 실패 코드도 그것을 번역하는 앱의 application 계층 카탈로그가 소유한다.** `SMS_SEND_NO_RESPONSE`·`SMS_SEND_FAILED`·`SMS_SEND_API_ERROR`·`MAIL_SEND_FAILED`는 `WebErrorCode`, `ADMIN_DONG_BOUNDARY_FETCH_FAILED`는 `BatchErrorCode`에 있다. 벤더 어댑터는 이 코드를 던지지 않는다. 실패를 결과 record로 돌려주고, 그 앱의 application 서비스가 번역한다. 외부 연동 전용 에러 카탈로그·예외 타입을 따로 두지 않는다 — 구조가 같은 별도 카탈로그는 핸들러가 놓치기 쉬워, 502로 의도된 외부 연동 실패가 500으로 응답되는 결함을 낳는다.

- **`ErrorCodeSpec`** (`domain`의 `com.tastyhouse.domain.exception`): `int getHttpStatusCode()`·`String getCode()`·`String getDefaultMessage()` 세 메서드만 갖는 순수 Java 인터페이스다. `httpStatusCode`가 `int`인 이유는 domain이 프레임워크-프리이기 때문이며, HTTP 상태 해석은 api 모듈 핸들러가 한다. 구현체는 `DomainErrorCode`와, `ApplicationErrorCodeSpec`을 거친 application 계층 enum 5개다.
- **받는 타입이 같은 예외 서브클래스를 만들지 않습니다**: 생성자 파라미터 타입이 다른 계층별 예외(`DomainException`·`ApplicationException`)만 둔다. **생성자를 위임만 하고 받는 타입이 같은 서브클래스**는 만들지 않는다. 전용 `@ExceptionHandler`를 모듈마다 추가하지 않는다.
- **표현 계층은 `BusinessException`을 타입으로 잡지 않고 `ErrorResponses`로 판정합니다**: 두 `GlobalExceptionHandler`는 전용 `@ExceptionHandler(BusinessException.class)` 메서드를 갖지 않는다 — 그 메서드가 있으면 표현 계층이 `com.tastyhouse.domain.exception`을 import해야 하고, presentation의 domain 의존을 끊을 수 없다([결정 0025](../../AGENTS.md#decision-0025)).

  | 항목 | 현재 |
  |---|---|
  | `BusinessException` 처리 | `@ExceptionHandler(Exception.class)` 폴백(web-api `handleException` · api-common-module `handleUnexpected`)이 먼저 `ErrorResponses.resolve(e)`를 호출해, 값이 있으면 `warn("BusinessException [{}]: {}")` 로그 후 그 `status`·`code`·`message`로 `ProblemDetail`을 만들고, 없으면 500 |
  | 판정 주체 | `application`의 `com.tastyhouse.application.shared.error.ErrorResponses`(정적 유틸) → `ErrorDescriptor(int status, String code, String message)` |

  - **`resolve`는 최상위 예외가 `BusinessException`(하위 타입 포함 — `DomainException`·`ApplicationException`·`ResourceNotFoundException`)일 때만 값을 돌려주고, `getCause()`를 따라가지 않습니다.** 전용 핸들러도 최상위 타입만 매칭했으므로 그와 같은 의미이며, cause를 따라가면 오늘 500으로 응답되는 "래핑된" 예외가 조용히 4xx로 바뀝니다. 메시지는 예외의 `getMessage()`입니다.
  - **빈이 아니라 정적 유틸이고, AOP로 번역하지 않습니다** — 근거는 `application-core/AGENTS.md`의 `ErrorResponses` 항목.
- **표현 계층이 직접 쓰는 에러코드 상수는 `ApiErrorCode`에 둡니다**: 핸들러·필터는 `com.tastyhouse.apicommon.exception.ApiErrorCode`를 직접 쓴다(`RATE_LIMIT_EXCEEDED`·`ACCESS_DENIED`·`AUTH_REQUIRED`·`INVALID_INPUT`). 표현 계층이 새 상수를 써야 하면 `ApiErrorCode`에 추가한다. application 계층 enum과 code가 겹치면 미러로 봉인하고 `ErrorCatalogConventionTest`의 `MIRRORED_CODES`에 등재한다.
- **에러코드를 도메인(컨텍스트)별로 쪼개지 않습니다**: 주문·쿠폰·상점처럼 **컨텍스트 축으로** enum을 나누지 않는다. 얻는 것이 파일 분할뿐이기 때문이다. 카탈로그는 **계층·모듈 축으로만** 나누며(지금 7개), 근거는 "변경 이유(어느 계층·어느 앱의 실패인가)"와 "컴파일 게이트"다.
- **`ErrorCatalogConventionTest`가 카탈로그 규약을 지킵니다**: `application-core`의 이 테스트가 7개 카탈로그 전체에 대해 검사한다. **기존 위반은 wire 계약이라 고치지 않고 봉인 목록으로 통과시키며, 목록이 낡으면 짝 테스트가 실패한다.** 봉인 목록에 새 항목을 추가하지 말고, 신규 상수는 규약을 지킨다.
- **응답 `code` 문자열과 상태코드는 wire 계약입니다**: 프론트가 `code`로 분기하므로 기존 값을 바꾸지 않습니다. 신규 상수 추가는 additive라 안전합니다. 상수명과 `code`가 의도적으로 다른 경우(채널 어휘 통일로 상수명만 `SMS_`/`MAIL_`로 바꾼 6개)도 봉인 목록에 있습니다.
- **`ResourceNotFoundException`은 두고, `AccessDeniedException`은 두지 않습니다**: 전자(`application.shared.exception`)는 catch 구분과 의도 표현에 가치가 있다. 후자는 Spring Security의 `AccessDeniedException`과 **이름이 같아**, import 한 줄 실수로 응답 계약이 조용히 달라질 위험이 있다. **권한 예외는 403 에러코드(`*_ACCESS_DENIED`)를 담은 `ApplicationException`(domain 코드면 `DomainException`)으로 던진다.**
- **필터 단계와 advice 단계는 같은 `errorCode`를 냅니다**: 서블릿 필터(`JwtAuthenticationEntryPoint`·`JwtAccessDeniedHandler`)는 advice를 타지 않아 `ProblemDetail`을 직접 직렬화한다. 그래도 `ApiErrorCode.AUTH_REQUIRED`(401)·`ApiErrorCode.ACCESS_DENIED`(403)의 `code`를 `setProperty("errorCode", ...)`로 담아 **클라이언트가 보는 계약을 advice 단계와 맞춘다.**
- **`ProblemDetails`(api-common-module)가 조립을 담당합니다**: `HttpStatus.resolve()` null 폴백과 `errorCode` property 부착 로직은 두 전역 핸들러가 이 static 유틸 하나를 공유한다. **`@Valid` 검증 실패(`MethodArgumentNotValidException`)는 두 핸들러 모두 400 + `errorCode: INVALID_INPUT`이다.** 응답 계약 차이(검증 실패 `detail` 메시지 형식 등)는 메시지를 만드는 쪽에 있고 조립에는 없으므로 핸들러는 모듈별로 유지합니다.
- **batch-module은 이 체계를 쓰지 않습니다**: HTTP 경계가 없어 응답 계약이 존재하지 않으므로 에러코드를 강제하지 않고, raw `RuntimeException` 대신 `BatchJobException`(`application.shared.exception`)을 던져 배치 실패를 식별합니다. 스케줄러가 이를 잡아 로그로 남기고 다음 주기에 재실행하는 잡 단위 격리는 정상 설계이므로 재던지도록 바꾸지 않습니다.

reference 구현:
- `domain`의 `exception/ErrorCodeSpec`·`BusinessException`·`DomainException`·`DomainErrorCode`
- `application`의 `shared/exception/ApplicationErrorCodeSpec`·`ApplicationException`·`ResourceNotFoundException`·`ApplicationErrorCode`·`BatchJobException`, 그리고 앱 모듈별 `shared/exception/{Web,Admin,Ceo,Batch}ErrorCode`
- `api-common-module`의 `exception/ApiErrorCode`·`ProblemDetails`·`GlobalExceptionHandler`(admin/ceo 공용)
- `web-api`의 `GlobalExceptionHandler`(계약 차이로 자체 유지)
- `security-module`의 `JwtAuthenticationEntryPoint`·`JwtAccessDeniedHandler`
- `application`의 `shared/error/ErrorResponses`·`ErrorDescriptor`
- 가드 테스트 `ErrorCatalogConventionTest`·`ErrorCatalogSnapshotTest`·`ErrorResponsesTest`
