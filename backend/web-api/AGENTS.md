<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-06-02 | Updated: 2026-07-31 -->

# web-api

## Purpose
최종 사용자용 REST API 애플리케이션 (실행 가능한 Spring Boot bootJar). **application 계층은 `application-core`·`web-application` 모듈에 있고, 이 모듈은 인바운드 어댑터(컨트롤러 + `request/`·`response/`)와 config·security 정책·전역 예외 핸들러·부트스트랩만 담당한다.** 컨트롤러는 `com.tastyhouse.application.<ctx>.port.in`의 UseCase 인터페이스만 주입한다.

JWT 필터체인·Spring Security 정책·Redis 캐시·요청 제한(rate limit)·로깅 설정은 계속 이 모듈에 있다. 다만 **서블릿-프리 인증 타입**(`JwtTokenProvider`·`TokenService`·`CustomUserDetails`·`CustomUserDetailsService`)은 `application`의 `auth/{token,security}`로 이동했다 — 자세한 판단 근거는 `application-core/AGENTS.md`의 "auth가 왜 여기까지 왔나" 참고.

> **`application`의 자바 패키지는 `com.tastyhouse.application` 하나를 코어와 앱 모듈이 나눠 쓴다.** 앱 소속은 마커 애노테이션이 아니라 Gradle 모듈이 표현한다 — 이 모듈이 주입하는 web 전용 UseCase·Command·서비스는 `web-application` 모듈에 있다(패키지는 `com.tastyhouse.application..`). 다른 앱의 UseCase·Command는 이 모듈의 클래스패스에 없어 컴파일 에러다. ([결정 0036](../AGENTS.md#decision-0036))

## Key Files
| File | Description |
|------|-------------|
| `build.gradle` | `application`·`security-module`·`api-common-module`을 `implementation`으로 의존(컴파일 타임에 구체 타입을 직접 참조하는 소비처가 있다), `infrastructure:persistence`·`infrastructure:mybatis`(notice MyBatis 레거시 구현 — JPA가 `@Primary`라 주입되지 않는다)·`infrastructure:file-storage`(firebase를 묶은 파일 저장 스타터)·`infrastructure:oauth`(소셜 로그인 벤더 4종을 묶은 코드 없는 스타터)·`infrastructure:pg`·`infrastructure:mail`·`infrastructure:sms`·`infrastructure:redis`·`logging-module`은 **`runtimeOnly`**(앱 `ModuleScanConfig`가 패키지 문자열로 스캔하므로 앱이 그 모듈의 클래스를 컴파일 타임에 볼 필요가 없다) + web, security, data-redis, aop, validation, JJWT, springdoc (p6spy는 logging-module이 api로 전이). webflux는 리포 전체에서 제거됐다(외부 HTTP 호출은 동기 `RestClient`). QueryDSL 의존은 없다 |
| `src/main/resources/` | `application.yml` 등 환경 설정 (로깅 설정은 logging-module의 `application-logging.yml`을 import) |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `src/main/java/com/tastyhouse/webapi/` | 컨트롤러·인증·설정 등 프레젠테이션 코드 루트 (see `src/main/java/com/tastyhouse/webapi/AGENTS.md`) |
| `src/test/` | 컨트롤러/통합 테스트 (`spring-security-test`) |

## For AI Agents

### Working In This Directory
- **presentation(인바운드 어댑터) 레이어만 담당한다**: 컨트롤러는 도메인을 직접 호출하지 않고 `application`의 UseCase 포트를 통해서만 호출한다. JPA Repository·`EntityManager`를 직접 주입하지 않는다.
  - **이 모듈에 `@Service` 빈을 두지 않는다**: application 계층은 `application`이 소유하며, `architecture/LayerRulesTest#apiModuleMustNotContainApplicationLayer`가 이를 강제한다. `@RestController`는 `..adapter.in.web..`에만 둔다(짝 규칙 `restControllersShouldResideInWebAdapterPackage`).
  - **컨텍스트 패키지는 3층 구조다**: `<ctx>/adapter/in/web/`(컨트롤러) + `<ctx>/adapter/in/web/request/`(Request record) + `<ctx>/adapter/in/web/response/`(Response record). `application-core/`은 이 모듈에 없다(`application` 소유).
  - 아래 CQRS 서술은 **`application` 모듈의 규칙**이며, 컨트롤러가 어느 포트를 주입할지 판단할 때 참고한다.
  - **유스케이스당 서비스 1개**가 이 모듈이 기대는 표준 구조다(규칙 정본은 [backend/docs/conventions/ports-cqrs.md](../docs/conventions/ports-cqrs.md#application-서비스-cqrs-분리-규칙-도메인commandservice도메인queryservice), 진행 순서는 `docs/tasks/usecase-service-split/README.md`, 경위는 [결정 0043](../application-core/AGENTS.md#decision-0043)). web은 전환이 끝나 `{도메인}CommandService`/`{도메인}QueryService`가 하나도 남지 않았다. 연산 하나 = 포트(`<ctx>/port/in/`) 하나 = 서비스(`<ctx>/service/`) 하나이며, 컨트롤러는 연산마다 그 포트를 주입한다.
    - 명령 서비스 `{도메인}{동작}Service`(포트 `{도메인}{동작}UseCase`, 클래스 `@Transactional`): domain write 포트(`XxxLoadPort`·`XxxSavePort`)·도메인 서비스만 주입. 생성/수정/삭제/상태전이를 수행하고 **식별자만 반환**한다. POJO 도메인은 더티 체킹이 없으므로 변경 후 반드시 `repository.save(domain)`을 호출한다. 원본에 클래스 레벨 트랜잭션이 없던 연산(PG 왕복·재시도 루프·인증)은 원래 속성을 그대로 옮겼다 — 예: `reservation/service/ReservationCreateService`·`auth/service/MemberLoginService`는 트랜잭션 없음.
    - 조회 서비스 `{도메인}{관점}QueryService`(포트 `{도메인}{관점}QueryUseCase`, 클래스 `@Transactional(readOnly = true)`): `com.tastyhouse.application..port.out`의 `{Ctx}QueryPort` 인터페이스만 주입(`infrastructure:jpa`의 DAO 구현체는 알지 않는다). **조회만 담당하고 `*Result`를 그대로 반환한다** — Response 조립은 이 모듈의 Response record(`from(XxxResult)`)가 맡는다.
    - reference(전부 `web-application`): 조회 전용 `notice/service/NoticeListQueryService`·`banner/service/HomeBannerListQueryService`·`policy/service/PolicyTermsOfServiceLatestQueryService`, 명령 전용 `bug/service/BugReportCreateService`·`partnership/service/PartnershipRequestCreateService`, 둘 다 있는 컨텍스트 `order/service/OrderCreateService` + `OrderDetailQueryService`·`OrderListQueryService`, 그리고 `payment/`·`reservation/`·`review/`·`shop/`.
    - 명령 서비스가 조회 포트(`*QueryPort`·`*QueryUseCase`)를, 조회 서비스가 write 포트를 서로 주입하지 않는다. command 결과 응답은 커밋 이후 컨트롤러가 조회 포트로 재조회해 조립한다.
    - 흐름 지향 서비스도 같은 형태로 나뉘었다 — 과거 `auth/MemberAuthCommandService`(`MemberAuthCommandUseCase`)는 `MemberLoginService`·`MemberSignUpService`·`MemberKakaoLoginService` 등 per-op 서비스로 나뉘었고, 파사드 `member/MemberService`(`MemberScreenUseCase`)는 **해체**됐다. 파사드의 순수 위임은 컨트롤러가 per-op 포트를 직접 주입하고, 여러 단계를 엮던 연산은 **트랜잭션 없는 조립 서비스 4개** `MemberVerifiedPasswordUpdateService`·`MemberVerifiedPersonalInfoUpdateService`·`MemberWithdrawWithLogoutService`·`MemberPasswordVerifyService`가 맡는다(트랜잭션은 내부 per-op 서비스가 갖는다 — 근거는 `application-core/AGENTS.md`의 "트랜잭션 경계를 파사드가 아니라 하위 서비스가 갖는 이유"). 등급·추천은 `grade/service/GradeInfoListQueryService`·`referral/service/ReferralMyListQueryService`, 파일 업로드는 `file/service/MemberFileUploadService`(과거 `api-common-module`의 `FileService` → `FileUploadCommandService`)다.
  - **이 모듈 전체가 domain-free다** — 컨트롤러뿐 아니라 `config..`·`security..` 등 어디서도 `com.tastyhouse.domain.*`를 import하지 않는다(ID는 `Long`, enum 후보는 `String`으로 받아 서비스에서 승격). `apiModuleShouldBeDomainModelFree`가 강제하며 carve-out은 없다 — 에러 응답은 `GlobalExceptionHandler`가 `com.tastyhouse.application.shared.error.ErrorResponses`로 판정하고, rate limit 상수는 `com.tastyhouse.apicommon.exception.ApiErrorCode#RATE_LIMIT_EXCEEDED`를 쓴다. ([결정 0025](../AGENTS.md#decision-0025))
  - **QueryDSL도 infrastructure도 모른다**: `src/main`에 `com.querydsl.*` import·`@QueryProjection` 선언·`com.tastyhouse.infrastructure..` import가 **전면 0건**이며, 이 모듈의 `architecture/LayerRulesTest`(ArchUnit)가 `shouldNotDependOnQuerydsl`·`shouldNotDependOnInfrastructurePersistence`·`controllersShouldNotDependOnQueryPorts`(읽기 포트 직접 주입 금지)로 차단한다. 명령 서비스의 읽기 포트 주입 금지(`commandServicesShouldNotDependOnQueryPorts`)는 서비스가 있는 `application-core`의 `LayerRulesTest`가 갖는다. 조회 계약(`{Ctx}QueryPort`·Result·SearchCondition)은 `com.tastyhouse.application..port.out..`에서 import한다(소유 모듈은 `application-core`).
- 도메인별 폴더(`member/`, `order/`, `shop/` …) 안에 `adapter/in/web/request/`·`adapter/in/web/response/` DTO를 둔다. **`response/`는 이 모듈이 소유한다** — 조립 주체가 QueryService에서 Response record 자신으로 바뀌었기 때문이다.
- **import 순서 — 자사 그룹**: 이 모듈의 자사 import는 `application`(2순위) → `apicommon`·`security`(4순위) → `com.tastyhouse.webapi.*`(5순위) 순서이며, `domain`·`infrastructure`는 레이어 규칙상 나올 수 없다. 5순위 안에서는 공용 인프라(이 모듈에 실재하는 것은 `config`·`exception`·`security`)를 도메인 전용(`<도메인>.adapter.in.web`·`request`·`response`)보다 **위**에 둔다. 각 서브그룹 내부는 알파벳순, 사이 빈 줄 없음. 상세·근거·예시는 [backend/docs/conventions/code-style.md](../docs/conventions/code-style.md#코딩-스타일-import-순서) 참고.
- **DTO 조립 시 `new` 직접 호출 지양**: 컨트롤러·서비스에서 response/condition을 `new`로 조립하지 않고, 대상 record 자신의 정적 팩토리 `of(...)`/`from(...)`로 위임한다. **Request record가 `toCommand(...)`를 소유**하고 컨트롤러가 `XxxCommand command = request.toCommand(...);`로 조립해 UseCase에 넘긴다(완전 매핑 — 매핑은 인바운드 어댑터의 책임). 경로 변수·인증 주체처럼 본문에 없는 값은 `toCommand`의 파라미터로 주입한다. **Response record는 `from(XxxResult)` 단일 인자 팩토리로 조립한다** — 도메인 모델은 import하지 않고 도메인 enum도 다루지 않는다. `*Result`가 `String`과 필요 시 `{field}Description`/`{field}DisplayName`을 싣고 온다. 그 밖의 계산(도메인 서비스·여러 포트 합성·시계·VO 언랩·enum 비-accessor)은 `application`이 `*View`/`*ViewResult`로 넘긴다. 예외: `PaginationResponse.from(PageResult<T>)`는 공용 페이징 계약(`com.tastyhouse.application.shared.port.out.page`) 위임이라 그대로 둔다. 상세는 루트 CLAUDE.md 참고.
- **식별자(`XxxId.of(id)`)는 지역 변수로 추출 후 넘긴다**: CQRS 전환으로 core command 서비스 호출과 command DTO 자체는 사라졌지만, 명령 서비스(`{도메인}{동작}Service`)가 Command의 `Long`을 domain VO로 승격하는 지점에서 이 관례가 유지된다 — `XxxId xxxId = XxxId.of(id);`로 먼저 추출한 뒤 write 포트·도메인 서비스에 전달하고, 인자 자리에 `.of(` 호출을 인라인하지 않는다(reference: `web-application`의 `reservation/service/ReservationCancelService` — 분리 전 이름은 `ReservationCommandService`). 대체된 인라인 한 줄을 `//` 주석으로 남기지 않는다. query(조회) 서비스 호출에 넘기는 `XxxId.of(id)`와 응답 변환 `XxxResponse.from(...)`은 인라인을 유지한다. 상세는 루트 CLAUDE.md 참고.
- **`record`는 별도 파일로 분리**: 서비스·컨트롤러 본문 안에 응답 record를 중첩 선언하지 않고 도메인 폴더의 `response/`에 `public record`로 둔다(reference: `notice/response/NoticeListItemResponse`, `order/response/OrderDetailResponse`). 표준 4필드 페이징 응답은 도메인 폴더에 만들지 않고 `common/PaginationResponse<T>` 공용 제네릭을 재사용한다. 조회 Result·SearchCondition은 `com.tastyhouse.application..port.out` 소유(소비 앱 수에 따라 `{앱}-application` 또는 `domain`)이고, **Response record는 이 모듈의 `<ctx>/adapter/in/web/response/` 소유다**. 상세는 루트 CLAUDE.md 참고.
- **GET 조회 파라미터는 개수와 무관하게(1개여도) `@ModelAttribute` Request record로 받는다**: 개별 `@RequestParam`을 나열하지 않고 `{도메인}SearchRequest`(`request/`, `public record`)로 묶어 `@Valid @ModelAttribute`로 받고, 페이징 `PageRequest`는 별도 인자로 병기한다. SearchRequest는 `toCondition()` 없는 순수 홀더로 두고 컨트롤러가 원시 필드로 언패킹해 `{도메인}QueryService`에 넘기며, 그 서비스가 infra `<ctx>/query/`의 `{도메인}SearchCondition.of(...)`로 조립한다(enum=`String`/`List<String>`, FK=`Long`, Swagger는 필드 `@Schema(allowableValues={...})`, 기본값은 compact constructor에서 정규화). 조회 파라미터가 없는(페이징만) GET·`@PathVariable`만 받는 단건 조회는 대상 아님. 상세는 루트 CLAUDE.md 참고.
- **`@PathVariable` 주 리소스는 `id`로 통일한다**: 컨트롤러가 `@RequestMapping`으로 이미 그 도메인에 스코프되므로 주 리소스 식별자는 단건 CRUD·중첩 하위 경로 모두 bare `id`로 쓰고 한 컨트롤러 안에서 `id`/`{도메인}Id` 혼재를 금지한다. 단, 한 경로가 서로 다른 애그리거트 식별자를 둘 이상 받을 때(예: `/members/{memberId}/orders/{orderId}`)만 각각을 `{도메인}Id`로 구분한다. 타입은 `Long` 유지(`@PathVariable Long id`) 후 `{도메인}CommandService`/`{도메인}QueryService`에서 `XxxId.of(...)`로 승격한다. 상세는 루트 CLAUDE.md 참고.
- **Request/Response record는 `@Schema`로 완전히 문서화한다**: 타입 레벨에 `@Schema(description = ...)`, 모든 필드에 `@Schema(description = ..., example = ...)`를 붙인다(컬렉션·중첩 record 필드는 example 생략 가능하나 description은 필수). Request는 Bean Validation 어노테이션 다음 줄에 `@Schema`를 두고 필수 필드는 `requiredMode = Schema.RequiredMode.REQUIRED`로 표시하며, enum 후보 `String`/`List<String>` 필드는 기존 `allowableValues = {...}`에 `description`을 병기한다(reference: `order/request/OrderCreateRequest`, `reservation/response/ReservationDetailResponse`). 상세는 루트 CLAUDE.md 참고.
- 401 처리도 비즈니스 예외와 동일하게 `BusinessException` 계열에 에러코드(401)를 담아 사용한다 — web 앱이 던지는 `AUTH_REQUIRED` 등은 `WebErrorCode`(web-application)이고, 필터 쪽 미러는 `ApiErrorCode.AUTH_REQUIRED`다. 전역 처리는 `exception/GlobalExceptionHandler`. 던지는 쪽은 application 서비스이고, 이 모듈은 `BusinessException`을 import하지 않는다 — 핸들러의 `Exception` 폴백 `handleException`이 `ErrorResponses.resolve(e)`로 상태·code·메시지를 얻는다(전용 `@ExceptionHandler(BusinessException.class)`는 없다). web-api 로컬 `UnauthorizedException`은 없다: errorCode 없는 401을 내보내 다른 401과 계약이 어긋났다. ([결정 0042](../AGENTS.md#decision-0042))

### Testing Requirements
- `@WebMvcTest` / `@SpringBootTest` + `spring-security-test`로 인증 흐름 검증.
- **레이어 경계는 `src/test/.../architecture/LayerRulesTest`(ArchUnit)가 강제**한다 — 이 모듈 클래스가 대상인 규칙만 여기 있다: `controllersShouldNotDependOnPersistencePorts`(규칙 이름 유지 — `port.out.write` 패키지의 `LoadPort`·`SavePort` 금지), `controllersShouldNotDependOnQueryPorts`, `shouldNotDependOnQuerydsl`, `shouldNotDependOnInfrastructurePersistence`(`com.tastyhouse.infrastructure.jpa..` 금지), `controllersShouldBeDomainFree`, `requestRecordsShouldBeDomainAndInfraFree`, `webAdaptersShouldNotDependOnApplicationServices`(`..adapter.in.web..` → `..application.service..` 금지), `apiModuleMustNotContainApplicationLayer`, `restControllersShouldResideInWebAdapterPackage`, `apiModuleShouldBeDomainModelFree`, `useCaseFieldsShouldBeNamedUseCase`, `controllersAndConfigsShouldNotBePublic`, `appModuleShouldNotEnableAsync`, `shouldDependOnOauthSpiOnlyNotProviderPackages`(아래 봉인 항목). 서비스·`port.in`이 대상인 규칙은 대상 클래스가 있는 `application-core`에 있다 — 서블릿·spring-web 플럼빙 금지는 `LayerRulesTest#applicationMustBeServletFree`(`MultipartFile`은 업로드 경계 타입이라 제외), CQRS 교차 주입 금지는 `LayerRulesTest#commandServicesShouldNotDependOnQueryPorts`, `port.in` 경계는 `#portInShouldNotDependOnWebPlumbing`·`#commandRecordsShouldBeBoundaryTyped`다(`applicationServicesShouldNotDependOnWebLayer`는 batch 잡 서비스만 보는 `BatchSchedulerRulesTest`에 있다). `allowEmptyShould(true)`를 쓰지 않으므로 대상 클래스가 0건이면 **공허 통과가 아니라 실패**로 드러난다.

### Common Patterns
- **JWT 인증 메커니즘(access/refresh 발급·검증·필터·EntryPoint·AccessDeniedHandler)은 `security-module`의 `com.tastyhouse.security.jwt`에 공유**된다. `web-application`의 `MemberJwtTokenProvider`(`@Component`)가 그 공용 provider를 상속해 `memberId` 클레임·`MemberUserDetails` 재구성을 주입하고, **web 전용 검증 토큰(휴대폰/이메일/개인정보/비밀번호 재설정) 발급 메서드만 추가**한다. **공용 필터 빈은 `security-module`의 `SecurityModuleConfig`가 등록**하므로 이 앱에 조립 코드가 없다 — `config/jwt/JwtConfig`는 삭제됐다.
- **부트스트랩은 `@Import`가 없고 스캔 중첩 클래스 둘만 갖는다**: `WebApiApplication`은 클래스 애노테이션으로 `@SpringBootApplication`만 갖고, static 중첩 `ApplicationLayerScanConfig`(`@ComponentScan` — 필터 없이 `com.tastyhouse.application`을 스캔한다. 클래스패스에 코어와 `web-application`만 있으므로 그 둘의 빈이 뜬다)를 품는다. 클래스에 `@ComponentScan`을 직접 달지 않는 것은 Spring 6.1에서 직접 선언이 `@SpringBootApplication`의 기본 스캔을 지우기 때문이다. 가드는 아래 `ApplicationLayerScanConfigTest`. 라이브러리 모듈(`infrastructure:*`·`security-module`·`logging-module`·`api-common-module`)은 두 번째 static 중첩 클래스 `ModuleScanConfig`(`@Configuration(proxyBeanMethods = false)` + `@ComponentScan(basePackages = {"com.tastyhouse.infrastructure", "com.tastyhouse.security", "com.tastyhouse.logging", "com.tastyhouse.apicommon.ratelimit", "com.tastyhouse.apicommon.identifier"})`)가 문자열로 스캔해 등록한다. web은 `apicommon.exception`을 넣지 않는다(자체 핸들러). 문자열이라 `runtimeOnly` 경계가 유지된다. `domain`은 `@Component`/`@Service`/`@Configuration`이 0건이라(도메인 서비스는 POJO, 빈 등록은 infra `<ctx>/config/<Ctx>DomainConfig`) 애초에 스캔 대상이 아니다. 조립의 상한은 루트 [CLAUDE.md 컴포지션 루트 규칙](../docs/conventions/modules.md#컴포지션-루트-규칙-조립은-실행-앱-모듈의-것--챕터-03) 참고. ([결정 0038](../AGENTS.md#decision-0038))
- **정책은 web-api에 잔류**: `config/security/`의 `SecurityConfig`(공개 경로·CORS 헤더 `X-Verify-Token` 등)·`PublicPaths`. `config/jwt/` 디렉터리는 없다.
- **`jwt.secret`은 admin-api와 반드시 달라야 한다**(web=`JWT_SECRET_WEB`). 동일 시크릿이면 회원 토큰이 admin 인증을 통과한다 — 상세는 `security-module/AGENTS.md`.
- 소셜 로그인은 `auth/{kakao,naver,apple,facebook}` — 실제 외부 호출은 벤더 모듈 `infrastructure:{kakao,naver,apple,facebook}-oauth`에 위임한다(앱은 스타터 `infrastructure:oauth`만 선언한다).
- 응답은 공통 래퍼로 일관화 — `ApiResponse`/`PaginationResponse`/`PageRequest`는 이 모듈이 아니라 **`api-common-module`(`com.tastyhouse.apicommon`) 소유**다. (과거 함께 있던 `FileService`는 이후 계층 재배치로 `application`의 `FileUploadCommandService`가 됐고, 유스케이스 분리로 지금은 `web-application`의 `file/service/MemberFileUploadService`다.)
- **`GlobalExceptionHandler`만은 이 모듈에 잔류**한다: web 전용 핸들러 3종(`NoHandlerFoundException`·`MissingServletRequestParameterException`·`MethodArgumentTypeMismatchException`)과 "필드명: 메시지" 형식의 검증 실패 응답이 admin/ceo와 다른 **응답 계약 차이**이기 때문이다. **핸들러가 2개가 되는 것은 스캔 범위가 막는다** — 이 앱의 `ModuleScanConfig`는 `com.tastyhouse.apicommon.exception`을 스캔하지 않는다. 실수로 넣으면 공용 핸들러와 이 모듈 핸들러의 기본 빈 이름 `globalExceptionHandler`가 겹쳐 기동이 실패하고, 그 전에 `ApplicationLayerScanConfigTest`의 목록 정확 일치 단정이 실패한다.
- **소셜 로그인은 `com.tastyhouse.application.auth.port.out` SPI로만 사용**한다: `web-application`의 `SocialLoginService` 1개가 `SocialOAuthClientRouter`로 `SocialOAuthClientPort`를 고르고 `SocialProfile`만 알며, 제공자별 wire DTO를 import하지 않는다. 임시토큰 저장소는 `SocialTempTokenRepository` 1개이고 포트는 `security-core`, Redis 구현은 `infrastructure:redis`에 있다. key prefix·`*_TEMP_TOKEN_EXPIRED` 에러코드(`WebErrorCode`)는 제공자별로 유지한다(key prefix 변경 금지). ArchUnit `shouldDependOnOauthSpiOnlyNotProviderPackages`가 강제. ([결정 0050](../infrastructure/oauth/AGENTS.md#decision-0050))
- **등록(POST) API는 생성된 `Long` id만 반환**한다: `ResponseEntity<ApiResponse<Long>>`로 PK 하나만 반환하고, **생성 직후 `{도메인}QueryService`로 재조회해 상세 DTO를 반환하지 않는다**(과거 이 모듈만 등록 8종이 재조회 DTO 형태였으나 전면 전환됨). 생성 응답 전용 래퍼 record(`OrderCreateResponse` 등)를 만들지 않고, 행을 생성하고도 `ApiResponse<Void>`를 반환하지 않는다(`signUp`·`follow`도 id 반환). 상세가 필요한 클라이언트는 그 id로 GET 상세를 호출한다. 파일 업로드(`FileApiController#upload`)·인증/토큰 발급(소셜 로그인·`signUpSocialAccount`·인증코드 확인 등)·토글(`toggleBookmark`·`toggleReviewLike`)·상태전이(payment `confirm`/`cancel`/`refund`)·POST-as-query(`getProductsBatch`)는 적용 제외. 상세는 루트 CLAUDE.md 참고.


## 설정 파일 (`src/main/resources/application.yml`)

서버 포트 `8080`, CORS 허용 오리진(`CORS_ALLOWED_ORIGINS`, 기본 `http://localhost:3000`), JWT 만료(access 1시간 / refresh 7일 / 로그인 상태 유지 30일), multipart 상한 10MB, 클라이언트 IP 판정 설정(`server.forward-headers-strategy: native` + `server.tomcat.remoteip.trusted-proxies: ${TRUSTED_PROXIES:}` — Tomcat `RemoteIpValve`가 `X-Forwarded-For`를 오른쪽부터 읽어 신뢰 프록시를 건너뛴다, [결정 0082](../api-common-module/AGENTS.md#decision-0082))를 담고, 공유 모듈의 설정을 `spring.config.import`로 끌어온다.

- **Redis 연결 설정은 이 파일이 갖지 않는다** — `infrastructure:redis` 모듈이 소유하고, 이 파일은 `classpath:application-redis.yml`을 import할 뿐이다. Redis 접속 정보를 바꿔야 하면 이 파일이 아니라 `infrastructure/redis/src/main/resources/application-redis.yml`을 본다.
- **`.env`를 `optional:file:.env[.properties]`와 `optional:file:backend/.env[.properties]` 두 경로로 선언한다.** `spring.config.import`의 `file:` 상대경로는 **JVM 작업 디렉터리(CWD) 기준으로 해석**되므로, 한 경로만 선언하면 실행 위치에 따라 `.env`가 조용히 로드되지 않는다. 두 줄을 함께 두어 **모노레포 루트에서 실행하는 경우와 `backend`에서 실행하는 경우를 모두 지원**한다. `optional:` 접두어라 없는 쪽은 건너뛴다. 그 밖의 디렉터리에서 `java -jar`를 실행하면 두 경로 모두 빗나가 DB 접속 정보 같은 필수 환경변수가 비므로, 실행 디렉터리 규칙은 루트 `CLAUDE.md`의 "실행 디렉터리(CWD) 주의"를 따른다.
- **`classpath:application-mybatis.yml`을 import한다 (notice-mybatis-legacy로 추가).** `infrastructure:mybatis`가 소유한 MyBatis 자체 설정(`mybatis.mapper-locations: classpath*:mapper/**/*.xml`)을 끌어온다. 이 import 없이 의존만 추가하면 매퍼 XML 위치를 몰라 MyBatis 매퍼 호출 시점에 `BindingException`이 난다. 모듈 의존(`build.gradle`의 `runtimeOnly`)과 이 import는 항상 쌍으로 넣고 뺀다.
- `jwt.secret`은 ``JWT_SECRET_WEB``를 읽는다(앱별로 반드시 달라야 하는 이유는 위 참고).
- 소셜 로그인 4종(kakao·naver·facebook·apple)의 client-id·secret·redirect-uri는 **이 파일이 갖지 않는다** — 채널·벤더 분할로 각 벤더 모듈의 `application-{vendor}-oauth.yml`(`oauth.{vendor}.*`)이 소유하고, 이 파일은 `classpath:application-oauth.yml` 한 줄만 import한다(그 파일이 벤더 yml 4개를 중첩 import한다). 분할 전 이 파일에 있던 `kakao.*`·`naver.*`·`facebook.*`·`apple.*` 블록은 삭제됐다. 환경변수 이름(`KAKAO_CLIENT_ID` … `APPLE_PRIVATE_KEY`)은 그대로이며, 값이 없거나 해석되지 않으면 벤더 record 검사로 **기동이 실패**한다(`infrastructure/oauth/AGENTS.md`).

## 앱 수준 통합 테스트

`@SpringBootTest` + MockMvc로 이 앱 컨텍스트 전체(보안 필터·트랜잭션·커밋 후 리스너 포함)를 Testcontainers MySQL·Redis 위에 띄워 **HTTP → 서비스 → 실제 DB**를 검증합니다. `@Tag("integration")`이라 `./gradlew build`에는 포함되지 않습니다([결정 0085](../AGENTS.md#decision-0085)).

테스트를 추가할지·무엇부터 덮을지는 [가드·통합 테스트 추가 판단 기준 (사용자 피해 질문)](../AGENTS.md#가드통합-테스트-추가-판단-기준-사용자-피해-질문)을 따릅니다.

- **거절(403·400·409) 테스트는 허용 대조 케이스와 짝으로 둡니다.** 예: 타인은 403, 소유자는 200. 테스트가 토큰 오류·시드 누락 같은 엉뚱한 이유로 거절돼도 통과하는 거짓 통과를 막기 위해서입니다. 대조 케이스를 같은 시드의 다른 테스트가 맡고 있으면 그 테스트 ID를 밝힙니다.

보통은 리포 루트의 `python3 backend/scripts/integration_guard.py run`이 변경 경로로 대상을 판정해 실행하고 스탬프를 남깁니다([결정 0091](../AGENTS.md#decision-0091)). 아래는 한 태스크만 직접 돌릴 때의 명령입니다.

```bash
cd backend
DOCKER_HOST=unix://$HOME/.docker/run/docker.sock \
TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock \
./gradlew :web-api:integrationTest
```

| 파일 (`backend/web-api/src/test/java/com/tastyhouse/webapi/integration/`) | 역할 |
|---|---|
| `support/IntegrationTestSupport` | 모든 통합 테스트의 부모(abstract). 컨테이너·컨텍스트·대체 빈·공통 `@BeforeEach`(`resetIntegrationState`). 앱 커넥션 풀을 거치지 않는 JDBC 접속 헬퍼 `openAppUserConnection()`(컨테이너 앱 계정)·`openRootConnection()`(root, 비밀번호는 `MySQLContainer`가 앱 계정과 같게 설정 — `information_schema.INNODB_TRX` 같은 `PROCESS` 권한 뷰용). 빈·프로퍼티가 아니라 컨텍스트를 늘리지 않습니다 |
| `support/IntegrationFixtures` | 정리(`DELETE`)·시드용 `JdbcTemplate` 헬퍼. 빈이 아니라 기반 클래스가 테스트마다 만들어 `fixtures`로 제공. `insertMember`는 호출마다 다른 휴대폰 번호를 넣는다(고정값이면 `uk_member_phone_number_active` 위반). 배달 주문 시드는 `insertAdminDong`·`insertShopDeliveryArea`·`insertDeliveryTipTier`·`insertDistanceTipSetting`·`insertRegionTipSetting`·`insertRegionTip`·`insertMemberDeliveryAddress`(행정동 null 허용, 좌표 필수). 옵션 시드는 `insertOptionGroup(ownerProductId, name)`(일반·선택·노출)·`insertOption(groupId, name, additionalPrice)`(노출·품절 아님)·`linkOptionGroup(productId, groupId)`. 개인컵 시드는 `insertCupDepositOptionGroup(ownerProductId, name)`(`CUP_DEPOSIT`·선택·0~1개)·`insertPersonalCupOption(groupId, name, personalCupDiscountAmount)`(추가금 0·컵 개수 없음)이고 링크는 똑같이 `linkOptionGroup`으로 넣음 — 메뉴가 옵션 묶음을 쓸 수 있는지는 `PRODUCT_OPTION_GROUP_LINK` 행이 정하므로 링크까지 넣어야 주문이 통과합니다. 리뷰 시드는 `insertOrderProduct(orderId, productId, name, price)`·`insertReview(memberId, shopId, productId, content, rating)`·`insertMenuReview(memberId, shopId, productId, orderId, orderProductId, rating)`·`insertApprovedReviewBlindRequest(reviewId, shopId, ceoId)`(승인 상태 요청 + 같은 원본의 `SHOP_REQUEST_INDEX` 행 — 동의 처리가 색인 동기화에서 행을 찾지 못하면 404가 나므로 함께 넣음). 리뷰 상세 조회(수정 응답 포함)는 가게의 역과 내부 조인하므로, 리뷰를 수정·조회하는 테스트는 `insertStation(name)`으로 만든 역을 `insertShop(name, stationId)`에 넘깁니다(`insertShop(name)`은 없는 역 1을 가리켜 상세 조회가 404). 예약주문 시드는 `insertDailyOpen24Hours(shopId)`(매일 24시간 영업)·`insertDailyBreakTime(shopId, startTime, endTime)`(자정을 넘는 구간 허용)·`insertShopSuspension(shopId, orderMethod, startAt, endAt)`(`orderMethod`가 null이면 전체 중지)·`setScheduledOrderEnabled(shopId, enabled)`·`setShopHidden(shopId)`. 거절 규칙 시드용 컬럼 변경(jdbc UPDATE 한 줄)은 `setCouponMinOrderAmount`·`setCouponDeleted`·`setCouponUseStartAt`·`setMemberCouponExpiredAt`·`setShopMinOrderAmount`·`setProductDiscountPrice`(상품 할인가 — 주문의 상품 할인은 `PRODUCT.discount_price`에서 나옴) |
| `support/LockWaits` | `awaitLockWait(root, timeout)`: `INNODB_TRX`에 `trx_state = 'LOCK WAIT'`가 생길 때까지 200ms 간격으로 폴링하고 상한을 넘기면 실패. ceo-api `support/LockWaits`를 복제했다. **간격을 0.1초 이하로 줄이지 않는다** — `INNODB_TRX`는 마지막 읽기 뒤 0.1초가 지나야 내부 버퍼를 갱신해 실제 대기를 놓친다. W2는 같은 폴링을 클래스 안 private 메서드로 둔 채 옮기지 않았다 |
| `support/AccessTokenIssuer` | 이 앱의 `MemberJwtTokenProvider` 빈으로 실제 서명된 access token 발급. `member(memberId)`(`ROLE_USER`)·`issue(memberId, role)`, `bearer(token)` |
| `support/OrderCreateBody` | 주문 생성 `POST /api/orders/v1` 요청 본문 조립 record. `singleProduct(...)`로 옵션 없는 단일 상품 정상 본문을 만들고, `with{필드}(값)`으로 한 필드만 바꾼 본문을 만듭니다. `delivery(shopId, productId, productPrice, deliveryAddressId, deliveryTipAmount)`는 배달 주문 본문(`DELIVERY`, 쿠폰·포인트 없음, `finalAmount = productPrice + deliveryTipAmount`)입니다. `deliveryAddressId`가 null이면 JSON에서 생략해 포장 본문은 이전과 같습니다. `withOptions(List<OrderOptionSelection>)`는 주문 상품에 옵션 선택(`groupId`·`optionId`)을 싣습니다. 비어 있으면 `options` 필드를 생략해 기존 본문과 같습니다. `withScheduledAt(LocalDateTime)`은 예약주문의 수령 시각을 싣고, null이면 `scheduledAt` 필드를 생략합니다. C4와 `OrderAmountTamperIntegrationTest`의 단일 메뉴 시나리오가 함께 씁니다(메뉴가 2개인 M30·M33은 JSON을 직접 만듦) |
| `support/PgConfirmResults` | PG mock이 돌려줄 `PgConfirmResult` 조립. `approved(paymentKey, pgOrderId, 승인금액, 주문금액)`·`rejected(paymentKey)`·`failed(paymentKey, PgConfirmFailure, errorCode)`(`success=false`, `detail` null). P1~P7·F1·U0~U8이 함께 씁니다 |
| `support/PgLookupResults` | PG mock `lookupPayment`가 돌려줄 `PgPaymentLookupResult` 조립. `approved(...)`(내부에서 `PgConfirmResults.approved` 재사용 — `detail` 채움)·`notApproved(paymentKey)`(failure `REJECTED`)·`unknown(paymentKey)`(failure `UNKNOWN`). 실패 쪽 `detail`은 null. U1~U8이 씁니다 |
| `support/PgCancelResults` | PG mock `cancelPayment`가 돌려줄 `PgCancelResult` 조립. `succeeded()`(`success=true`, 나머지 null)·`failed(PgCancelFailure, errorCode)`. 토스 에러코드 상수(`ALREADY_CANCELED_PAYMENT`·`NOT_FOUND_PAYMENT`·`FORBIDDEN_CONSECUTIVE_REQUEST`·`PG_SERVER_ERROR`·`NOT_CANCELABLE_PAYMENT`·`NOT_MATCHES_REFUNDABLE_AMOUNT`)를 두어 `TossPaymentGatewayAdapter#toCancelFailure`의 failure↔에러코드 짝을 맞춥니다. C6(예외 스텁)을 뺀 C1~C11이 씁니다 |
| `support/PgCancelLookupResults` | PG mock `lookupCancellation`이 돌려줄 `PgCancelLookupResult` 조립. 어댑터 매핑 그대로 `canceled()`(`CANCELED`)·`notCanceled()`(`NOT_CANCELED`/`DONE`)·`partialCanceled()`(`UNKNOWN`/`PARTIAL_CANCELED`)·`paymentMismatch()`(`UNKNOWN`/`PAYMENT_MISMATCH`)·`lookupNotFound()`(`NOT_CANCELED`/`NOT_FOUND_PAYMENT`)·`lookupUnknown(errorCode)`(`UNKNOWN`). C3·C4·C6·C7(대조 포함)·C10이 씁니다 |
| `ContextBootIntegrationTest` | 스모크 S1~S3: 컨텍스트 기동, `GET /api/orders/v1?page=0&size=10`(토큰 없으면 401, 회원 토큰이면 200) |
| `member/MemberUpdateWithdrawalRaceIntegrationTest` | 프로필 수정 `PUT /api/members/v1/me/profile` × 탈퇴 경합 W1~W2. 탈퇴 대역(별도 JDBC 연결)이 회원 행을 `FOR UPDATE`로 잠그고 `DELETED`로 바꾼 채(미커밋) 요청을 보내 `LockWaits`로 잠금 대기를 관측한 뒤 대역을 커밋·롤백한다: 탈퇴 커밋(W1)은 200·닉네임 변경·`DELETED` 유지, 대조로 탈퇴 롤백(W2)은 200·닉네임 변경·`ACTIVE`. 수정 전후를 가르는 단언은 최종 `member_status`다. 개인정보·비밀번호 수정은 같은 한 줄 변경이고 `ContendedStateLockRulesTest`가 지키므로 따로 두지 않는다([결정 0116](../../docs/domain/member.md#decision-0116)) |
| `review/ReviewUpdateHiddenRaceIntegrationTest` | 리뷰 수정 × 관리자 숨김 경합 H1·H2. 숨김 대역(별도 JDBC 연결)이 리뷰를 숨김으로 바꾼 채(미커밋) 작성자가 수정을 요청하고 `LockWaits`로 잠금 대기를 관측한다: 대역 커밋이면 새 내용과 숨김이 함께 남고 응답은 404 `REVIEW_NOT_FOUND`(숨긴 리뷰는 작성자에게도 감춘다, H1), 롤백이면 200·새 내용·공개 유지(H2, 대조). 수정 전 코드에서는 H1의 숨김이 풀려 실패한다([결정 0117](../AGENTS.md#decision-0117)) |
| `member/MemberDeliveryAddressDefaultRaceIntegrationTest` | 기본 배송지 변경 `PATCH /api/members/v1/me/delivery-addresses/{id}/default` 경합 D1·D2. 처음 기본은 C다. 다른 기본 변경 대역(별도 JDBC 연결)이 회원 행을 `FOR UPDATE`로 잠그고 C 해제·B 지정을 한 채(미커밋) A를 기본으로 바꾸는 요청을 보내 `LockWaits`로 잠금 대기를 관측한다: 대역 커밋이면 200·기본은 A 하나(D1), 롤백이면 200·C가 해제되어 A 하나(D2, 대조). C를 시드하지 않으면 수정 전 코드가 기다릴 행이 없어 대기 관측이 시간 초과로 실패한다. 잠금이 없고 DB 제약도 없던 코드에서는 D1의 기본 배송지가 A와 B 둘이 되어 실패한다([결정 0117](../AGENTS.md#decision-0117)). C 해제를 먼저 즉시 반영하지 않으면 D1·D2가 `uk_member_delivery_address_default` 위반으로 500이 된다([결정 0127](../../docs/domain/member.md#decision-0127)) |
| `member/MemberDeliveryAddressDefaultUniqueIntegrationTest` | 회원당 기본 배송지 1건 DB 제약(`uk_member_delivery_address_default`)과 저장 순서 U1~U5. 기본 C가 있는 회원에 기본 행을 직접 INSERT(U1)하거나 일반 주소를 기본으로 직접 UPDATE(U2)하면 `DuplicateKeyException`·기본 1건 유지. 같은 회원의 일반 주소 2건과 다른 회원의 기본 1건은 저장된다(U3, 대조). `POST /api/members/v1/me/delivery-addresses`를 `isDefault: true`로 호출하면 200·기본은 새 주소 하나(U4 — C 해제를 먼저 즉시 반영하지 않으면 500). 이미 기본인 C에 `PATCH …/{id}/default`를 호출하면 200·기본은 C 하나(U5). [결정 0127](../../docs/domain/member.md#decision-0127) |
| `member/MemberPhoneUniqueIntegrationTest` | 탈퇴하지 않은 회원끼리 휴대폰 번호 중복 금지(`uk_member_phone_number_active`). 직접 INSERT: 활성·정지 회원과 같은 번호는 `DuplicateKeyException`(U1), 탈퇴 2명과 활성 1명은 저장(U2, 대조). 가입 `POST /api/auth/v1/signup`: 활성 회원의 번호는 409 `MEMBER_PHONE_ALREADY_REGISTERED`(S1), 탈퇴 회원의 번호는 201(S2, 대조). 같은 번호의 미커밋 INSERT(별도 JDBC 연결)를 `LockWaits`로 기다리던 가입은 그쪽이 커밋되면 409(S3), 롤백되면 201(S4, 대조) — S3의 두 회원은 아이디·닉네임이 달라야 `username` UNIQUE가 먼저 걸리지 않는다. 번호 변경은 `MemberPersonalInfoUpdateUseCase`를 직접 호출한다: 남의 번호는 `MEMBER_PHONE_ALREADY_REGISTERED`·번호 유지(P1), 안 쓰는 번호는 저장(P2, 대조), 같은 번호의 미커밋 INSERT를 기다리던 변경은 그쪽이 커밋되면 `MEMBER_PHONE_ALREADY_REGISTERED`·번호 유지(P3 — UPDATE flush의 번역을 지킨다). 번호 변경 API `PUT /api/members/v1/me/personal-info`: 두 인증 토큰과 안 쓰는 번호는 200(P4), 남의 번호는 409 `MEMBER_PHONE_ALREADY_REGISTERED`(P5), 인증한 번호와 다른 번호는 400 `MEMBER_PHONE_MISMATCH`(P6), SMS 토큰이 없으면 400 `MEMBER_PHONE_SMS_REQUIRED`(P7), 다른 회원의 `X-Verify-Token`은 401 `AUTH_VERIFICATION_MISMATCH`(P8) — SMS 토큰은 비로그인 API가 발급해 번호만 증명하므로 회원 확인은 `X-Verify-Token`이 맡는다. 소셜 가입의 번호 충돌은 `MemberRegistrationServiceTest`가 맡는다([결정 0134](../../docs/domain/member.md#decision-0134)) |
| `member/MemberUsernameUniqueIntegrationTest` | 같은 아이디의 동시 가입 `POST /api/auth/v1/signup`: 같은 아이디의 미커밋 INSERT(별도 JDBC 연결)를 `LockWaits`로 기다리던 가입은 그쪽이 커밋되면 409 `MEMBER_USERNAME_DUPLICATED`·회원 1명(N1), 롤백되면 201(N2, 대조). 두 회원의 번호·닉네임이 달라야 `username` UNIQUE만 걸린다. 이름 없는 UNIQUE에 MySQL이 붙인 제약 이름이 `MemberPersistenceAdapter`의 상수와 같은지를 실제 MySQL로 지킨다([결정 0140](../../docs/domain/member.md#decision-0140)) |
| `auth/SocialSignUpIntegrationTest` | 소셜 가입 `POST /api/auth/v1/signup/social`: 두 인증 토큰이 입력값과 같으면 201·회원 1행·소셜 연결 1행·임시 토큰 삭제(G1, 허용 대조). 다른 번호의 토큰은 400 `MEMBER_PHONE_MISMATCH`(G2), 다른 이메일의 토큰은 400 `MEMBER_EMAIL_MISMATCH`(G3), 휴대폰 토큰이 없으면 400 `MEMBER_SIGNUP_PHONE_REQUIRED`(G4) — 셋 다 0행·임시 토큰 유지. 기존 회원과 같은 아이디는 409 `MEMBER_USERNAME_DUPLICATED`(G5), 같은 닉네임은 409 `MEMBER_NICKNAME_DUPLICATED`(G6) — 소셜 연결 0행. 이 API는 IP당 60초 10회 제한이 있고 공통 정리가 Redis를 비우지 않으므로 시나리오를 10개 넘게 늘리지 않는다([결정 0140](../../docs/domain/member.md#decision-0140)) |
| `payment/PaymentConfirmIntegrationTest` | 결제 승인 `POST /api/payments/v1/toss/confirm` P1~P7: 정상 승인, 금액 불일치(400 `PAYMENT_AMOUNT_MISMATCH`)·남의 결제(403 `PAYMENT_ACCESS_DENIED`)는 PG 호출 0회, 순차 재승인 400 `PAYMENT_NOT_PENDING_APPROVAL`, 동시 중복 승인의 DB 1회 반영과 같은 멱등키, PG 거절 시 결제 `FAILED`·주문 `PENDING`, PG 응답 금액 불일치 시 503 `PAYMENT_APPROVAL_UNCONFIRMED`·DB 불변 |
| `payment/PaymentCancelIntegrationTest` | 회원 결제 취소 `POST /api/payments/v1/{id}/cancel` X1~X4: PG 결제 완료 취소(PG 환불 1회·쿠폰 복원·포인트 환급·정산 행 `COMPLETED`), 현장결제 대기 취소는 PG 호출 0회, 남의 결제 403 `PAYMENT_ACCESS_DENIED`는 DB 불변, 재취소는 이중 환급 없음. 쿠폰·포인트 사용 시드는 `IntegrationFixtures#insertUsedBenefits` |
| `payment/PaymentConcurrentCancelIntegrationTest` | 동시 취소·미확정 취소·환불 요청 누적 D1~D3과 취소 리스 D1a~D1d(D1·D3은 `PaymentCancelUseCase`·`PaymentRefundRequestUseCase` 직접 호출): 같은 결제 동시 취소 2건은 `SUCCESS` 1건과 {`ALREADY_CANCELLED` 값 또는 409 `PAYMENT_CANCEL_UNCONFIRMED` 예외} 1건이고 PG `cancelPayment`는 정확히 1회이며 쿠폰 복원·포인트 환급 이력·`CANCELLATION` 정산 행이 1회, 승인 결과 대기 결제(`PENDING` + `pg_provider` 있음, `insertAwaitingPgPayment`)의 HTTP 취소는 409 `PAYMENT_CANCEL_UNCONFIRMED`·PG 취소 0회·상태 불변이고 `pg_provider` NULL 대기 결제는 200 `SUCCESS`(대조), 결제액 60% 환불 요청 2건 동시는 1건만 접수되고 1건은 400 `PAYMENT_REFUND_AMOUNT_EXCEEDED`(누적 ≤ 결제액)이며 순차 6,000+4,000은 둘 다 접수(대조), 취소 리스는 PG 진입 중(래치로 고정) 두 번째 요청이 409·PG 1회·조회 0회(D1a), 만료된 리스(`cancel_claimed_until` 과거)면 `SUCCESS`·PG 1회(D1b), 미만료 리스면 409·PG 0회·DB 불변(D1c), PG `REJECTED`로 `CANCEL_FAILED`가 된 뒤 `cancel_claimed_until`이 NULL이고 재취소 시 PG가 다시 호출됨(누적 2회, D1d). 회원 × 관리자 교차 경합은 [`cross-app-integration-test`](../cross-app-integration-test/AGENTS.md) C1~C6이 두 앱 jar를 함께 띄워 검증한다 |
| `payment/PaymentCancelPgFailureIntegrationTest` | 회원 결제 취소의 PG 거절·결과 불명 분기 C1~C11(응답은 200 `data.code`라 DB와 함께 단언): 거절(C1)·결제 없음(C2, `PG_CANCEL_NOT_FOUND`)은 조회 없이 `CANCEL_FAILED`·DB 불변, 취소 예외(C6)는 결과 불명과 같이 조회 1회로 확인 시 `SUCCESS`·혜택 복원 / 미확인 시 `CANCEL_FAILED`·`PG_CANCEL_UNKNOWN` 1회·DB 불변(2건), 이미 취소됨·결과 불명은 조회 1회로 전액 취소 확인 시 `SUCCESS`·혜택 복원(C3) / 비확정 5종·조회 예외·`pg_order_id` NULL이면 재취소 없이 `CANCEL_FAILED`·`PG_CANCEL_UNKNOWN` 1회(C4·C5·C8), 다른 취소 처리 중 거절은 조회 미확인 시 409 `PAYMENT_CANCEL_UNCONFIRMED`·확인 시 `SUCCESS`(C7·대조), PG 취소 도중 조리 시작은 `ALREADY_PREPARING`·`PG_DB_MISMATCH` 1회·결제 `COMPLETED` 잔류(C9), 결과 불명 실패 뒤 재시도는 조회로 회복되고 환급 1건(C10), `BALANCE_MISMATCH`(`NOT_MATCHES_REFUNDABLE_AMOUNT`)는 조회 `CANCELED`면 `SUCCESS`·혜택 복원 1회(C11). 단일 순차 요청이라 PG cancel·lookup 호출 횟수를 단언합니다 |
| `order/OrderConcurrencyIntegrationTest` | 주문 생성 C1~C4: 같은 쿠폰 동시 주문은 1건만 성공(`COUPON_NOT_AVAILABLE`), 같은 포인트 동시 주문은 1건만 성공(`POINT_INSUFFICIENT`), 쿠폰이 다르고 포인트가 같은 동시 주문은 교착 없이 1건만 성공하고 실패한 주문의 쿠폰은 미사용으로 롤백, 쿠폰+포인트 단건 `POST /api/orders/v1` |
| `order/OrderBasePriceIntegrationTest` | 메뉴 등록이 만드는 기본 가격 행(가격명 없음·`sort` 0)만 있는 메뉴의 결제 가격 G1·G2와 가격 행 없는 메뉴의 거절 G3. 등록 경로가 이 행을 실제로 만드는지는 admin-api `ProductBasePriceSyncIntegrationTest` B1과 ceo-api `ProductOwnerUpdatePriceIntegrationTest` U2가 본다. `PRODUCT.original_price`는 일부러 어긋나게 시드한다: 기본 가격 행 금액 주문은 200(G1), 어긋난 정가 금액 주문은 400 `ORDER_PRODUCT_AMOUNT_MISMATCH`·주문 0행(G2). 가격 행이 하나도 없는 메뉴를 정가 금액으로 주문하면 404 `PRODUCT_PRICE_NOT_FOUND`·주문과 주문 상품 0행(G3) |
| `order/ScheduledOrderAvailabilityIntegrationTest` | 예약주문을 수령 시각 기준으로 접수하는지 S1~S11([결정 0131](../../docs/domain/shop.md#decision-0131)). 수령 시각은 슬롯 조회의 세 번째 값을 그대로 쓴다. 지금 휴게·전체 중지·포장 중지여도 접수(S1·S3·S4), 즉시 주문은 거절(S2), 수령 시각이 휴게면 지금 영업 여부와 무관하게 400 `ORDER_SCHEDULED_AT_UNAVAILABLE`(S5·S11 — 같은 시각이 먼저 200임을 확인한 뒤 휴게를 넣음), 예약주문 끔·노출정지·매장 주문·미배정 거절(S6~S9), 주문방법 조회의 `scheduledOrderable`(S10) |
| `authz/ForeignResourceAccessIntegrationTest` | 타인 자원 접근 A1~A7: 남의 쿠폰으로 주문하면 403 `COUPON_ACCESS_DENIED`(타인 주문 0행·쿠폰 미사용), 남의 주문 상세·주문별 결제 조회는 403 `ORDER_ACCESS_DENIED`, 남의 주문으로 결제 개시는 403 `PAYMENT_ORDER_ACCESS_DENIED`(PAYMENT 0행), 남의 결제 환불 요청은 403 `PAYMENT_ACCESS_DENIED`(PAYMENT_REFUND 0행), 남의 예약 상세·완료 화면 조회는 403 `RESERVATION_ACCESS_DENIED`. 케이스마다 같은 시드의 소유자 200 대조가 짝으로 있습니다 |
| `authz/ReviewAuthzIntegrationTest` | 리뷰 소유권 V1~V14: 리뷰 수정 `PUT /api/reviews/v1/{id}`(V1 거절·V2 허용)·삭제 `DELETE`(V3·V4)는 남의 리뷰면 403 `REVIEW_ACCESS_DENIED`이고 내용·평점·행 불변, 메뉴 리뷰 수정 `PUT /api/menu-reviews/v1/{id}`(V5·V6)·삭제(V7·V8)는 403 `MENU_REVIEW_ACCESS_DENIED`, 게시중단 삭제 동의 `POST /api/reviews/v1/{reviewId}/blind/consent`(V9·V10)·거부 `…/blind/reject`(V11·V12)는 남의 리뷰면 **존재를 숨기는 404 `REVIEW_NOT_FOUND`**이고 리뷰 행·요청 `APPROVED` 불변(허용 동의는 리뷰 삭제·요청 `DELETED`), 리뷰 작성 정보 `GET /api/reviews/v1/write/order-items/{orderProductId}`(V13·V14)는 남의 주문 상품이면 403 `REVIEW_ORDER_ACCESS_DENIED`이고 `data` 없음. 403과 404가 섞인 것은 현행 응답 계약을 그대로 고정한 것입니다(리뷰 수정·삭제는 없는 id면 404·남의 id면 403, 메뉴 리뷰는 없는 id도 403, 게시중단 동의·거부는 남의 리뷰를 없는 리뷰로 숨김). 리뷰 수정은 `ReviewUpdateService#validateDeliveryRating`이 소유 검사보다 먼저 돌므로 거절 본문에 배달 평점을 넣으면 403 대신 400 `REVIEW_DELIVERY_RATING_NOT_ALLOWED`를 봅니다 — 본문에서 배달 평점을 빼 둡니다 |
| `authz/MemberDeliveryAddressAuthzIntegrationTest` | 배송지 소유권 W1~W6: 수정 `PUT /api/members/v1/me/delivery-addresses/{id}`(W1 거절·W2 허용)·삭제 `DELETE`(W3·W4)·기본 지정 `PATCH …/{id}/default`(W5·W6). 남의 배송지면 403 `MEMBER_DELIVERY_ADDRESS_ACCESS_DENIED`이고 주소·행 불변. W5는 거절된 요청 뒤에 **요청자 본인의 기존 기본 배송지가 그대로임**까지 단언합니다. 다만 `MemberDeliveryAddressChangeDefaultService`가 클래스 수준 `@Transactional`이라 403 예외에 롤백되므로, `MemberDeliveryAddressService#changeDefault`에서 기존 기본 해제를 소유 검사 앞으로 옮겨도 이 단언은 통과합니다 — 검사 순서 자체는 HTTP 통합 테스트로 고정할 수 없고, 이 단언이 잡는 것은 소유 검사 제거와 트랜잭션 경계 제거입니다. W6은 대상만 기본이 되고 주인의 기존 기본은 해제됨(해제를 먼저 즉시 반영하지 않으면 `uk_member_delivery_address_default` 위반으로 500 — [결정 0127](../../docs/domain/member.md#decision-0127)) |
| `order/OrderAmountTamperIntegrationTest` | 주문 금액 위변조 거절 M0~M7: 정상 본문에서 한 필드만 바꾸면 `OrderPlacementService#validateAmounts`의 대조 순서대로 400 `ORDER_PRODUCT_AMOUNT_MISMATCH`·`ORDER_PRODUCT_DISCOUNT_AMOUNT_MISMATCH`·`ORDER_COUPON_DISCOUNT_AMOUNT_MISMATCH`·`ORDER_TOTAL_DISCOUNT_AMOUNT_MISMATCH`·`ORDER_DELIVERY_TIP_AMOUNT_MISMATCH`·`ORDER_CUP_DEPOSIT_AMOUNT_MISMATCH`·`ORDER_FINAL_AMOUNT_MISMATCH`이고, 주문 0행·쿠폰 미사용·포인트 잔액과 이력 불변(한 트랜잭션 롤백). M0은 같은 시드의 허용 대조(200). `ORDER_POINT_DISCOUNT_AMOUNT_MISMATCH`는 계산값이 요청값 그 자체라 HTTP로 도달할 수 없어 다루지 않습니다. M8~M11은 배달 주문의 서버 계산 배달팁 대조입니다: 거리 할증(가게~주소 약 2,224m, 기본 1,000m 초과분 `PER_500M` 3단위 → 기본팁 3,000 + 1,500) M8 허용 200·`delivery_tip_amount` 4,500 / M9 할증을 뺀 3,000 요청 400 `ORDER_DELIVERY_TIP_AMOUNT_MISMATCH`·주문 0행, 지역 할증(행정동 X 2,000) M10 허용 200·5,000·`delivery_admin_dong_id` X / M11 3,000 요청 400·주문 0행. M8·M10이 M9·M11의 허용 대조이며, 시간·공휴일 할증은 실행 시각에 의존해 시드하지 않습니다. M12~M17은 금액 입력값 상한입니다([결정 0105](../../docs/domain/order.md#decision-0105)): M12 수량 100 → 400 `INVALID_INPUT`·주문 0행 / M13 수량 99 허용 200 / M12a 30,000,000원 × 99(int 넘침) → 400 `ORDER_AMOUNT_OUT_OF_RANGE` / M14 3,000원 포장 + 정액 5,000원 쿠폰을 잘린 3,000원으로 요청 → 200·`coupon_discount_amount` 3,000·최종 0 / M15 같은 쿠폰의 배달 주문(배달팁 4,500)에 5,000원 요청 → 400 `ORDER_COUPON_DISCOUNT_AMOUNT_MISMATCH`·쿠폰 미사용 / M16 배달 주문에 포인트 5,000 → 400 `ORDER_POINT_EXCEEDS_PAYABLE_AMOUNT`·잔액·이력 불변 / M16a 경계값 포인트 3,000 허용 200 / M16b 잔액 1,000P로 5,000 요청 → `POINT_INSUFFICIENT`보다 먼저 `ORDER_POINT_EXCEEDS_PAYABLE_AMOUNT` / M17 12,345원 + 정률 10%를 내림값 1,234로 요청 → 200. M15·M16이 배달 주문인 이유는 포장 주문이면 요청의 `finalAmount` `@Min(0)`이 먼저 막아 서비스 상한에 도달하지 않기 때문입니다. M18~M20은 옵션 입력입니다: M18 메뉴 10,000원 + 연결된 묶음의 옵션 추가금 2,000원 × 수량 3을 36,000원으로 요청 → 200·`total_product_amount` 36,000·`ORDER_PRODUCT_OPTION` 1행·`ORDER_PRODUCT`의 `total_option_price` 2,000과 `total_price` 36,000(`OrderPlacementService#place`의 옵션 합산식) / M19 추가금을 뺀 30,000원 요청 → 400 `ORDER_PRODUCT_AMOUNT_MISMATCH`·주문 0행 / M20 다른 메뉴에만 연결된 묶음을 실어 주문 → 404 `ORDER_OPTION_GROUP_NOT_FOUND`·주문 0행(`OrderProductValidationService#validateOptions`의 메뉴–묶음 연결 검사, M18이 허용 대조). M21~M28은 거절 규칙이 호출부에서 실제로 불리는지를 HTTP로 고정합니다(도메인 단위 테스트는 넘겨받은 숫자만 봄): M21 정가 16,000원·할인가(`PRODUCT.discount_price`) 14,000원 메뉴에 최소주문금액 15,000원 쿠폰 → 400 `ORDER_MINIMUM_AMOUNT_NOT_MET`·주문 0행·쿠폰 미사용·포인트 불변(정가로 판정하면 통과하므로 "상품 할인 후 금액" 기준까지 고정) / M22 할인가가 15,000원과 같으면 200·쿠폰 사용(M21의 경계 허용 대조) / M23 가게 최소주문금액 15,000원에 13,000원 메뉴 배달 주문(배달팁 4,500을 더하면 넘음) → 400 `SHOP_MINIMUM_ORDER_AMOUNT_NOT_MET`·주문 0행 — `OrderPlacementService`가 배달팁을 포함한 금액으로 판정하게 바뀌면 M23이 실패합니다(M24·M25는 통과) / M24 15,000원 메뉴 배달 주문 200(허용 대조) / M25 같은 13,000원 메뉴 포장 주문 200(포장 면제 대조) / M26 원장 삭제(`is_deleted = 1`) 쿠폰 → 400 `COUPON_NOT_AVAILABLE`(`CouponIssueService#useCoupon`이 삭제 포함 조회를 쓰므로 404가 아님) / M27 `use_start_at` 내일 → 400 `COUPON_NOT_YET_USABLE` / M28 회원 쿠폰 `expired_at` 어제 → 400 `COUPON_NOT_AVAILABLE`(`MemberCoupon#use`). M26~M28은 주문 0행·쿠폰 미사용·포인트 잔액과 이력 불변을 함께 단언하고, 허용 대조는 같은 시드의 M0입니다. M29·M30은 할인가(8,000원)가 픽업가(7,000원)보다 큰 메뉴의 포장 주문입니다([결정 0128](../../docs/domain/product.md#decision-0128)): M29 할인 0·결제 7,000으로 요청 → 200·`ORDER_PRODUCT.discount_price` NULL / M30 2,000원 할인 메뉴와 함께 담아 음수 할인이 상쇄된 옛 합계 1,000 요청 → 400 `ORDER_PRODUCT_DISCOUNT_AMOUNT_MISMATCH`·주문 0행, 할인 합계 2,000 요청 → 200. M31~M35는 개인컵 할인 상한입니다([결정 0129](../../docs/domain/order.md#decision-0129)). 200이면 `product_discount_amount`와 `final_amount`를 함께 단언하고, 400은 모두 `ORDER_PRODUCT_DISCOUNT_AMOUNT_MISMATCH`·주문 0행입니다: M31 3,000원 메뉴 + 개인컵 300원 × 3 → 할인 900·결제 8,100 200(허용 대조) / M32 500원 음료 + 개인컵 1,000원 포장 → 할인 500·결제 0 200 / M33 M32 음료 + 10,000원 메뉴 → 옛 할인 1,000 요청 400, 할인 500·결제 10,000 200 / M34 M32 음료 배달(배달팁 4,500) → 옛 할인 1,000 요청 400, 할인 500·결제 4,500 200 / M35 정가 3,000·할인가 500 메뉴 + 개인컵 1,000원 → 배달의 옛 할인 3,500 요청 400, 포장 할인 3,000·결제 0 200(상한을 할인가가 아니라 정가로 계산하면 실패) |
| `payment/PaymentRefundRequestGateIntegrationTest` | 환불 요청 게이트 `POST /api/payments/v1/{id}/refund`(본문 `refundAmount`·`refundReason`) R1~R3: R1 결제 완료·주문 `CONFIRMED` → 400 `PAYMENT_REFUND_ORDER_STATUS_INVALID`·`PAYMENT_REFUND` 0행(취소로 PG 자동 환불이 가능한 단계에 환불 요청까지 받으면 이중 환불) / R2 같은 시드에 주문만 `PREPARING` → 200·`PENDING` 1행(R1의 허용 대조) / R3 주문 `PREPARING`이어도 결제가 미완료(`insertPendingCardPayment`) → 400 `PAYMENT_NOT_COMPLETED`·0행. `PaymentRefundRequestService`는 결제 상태를 주문 상태보다 먼저 검사하므로 R3은 주문을 허용 상태로 두어 결제 검사만 걸리게 합니다. 소유권 403은 `ForeignResourceAccessIntegrationTest` A5가 맡습니다 |
| `payment/PaymentApplyFailureIntegrationTest` | PG 승인 후 DB 반영 실패 F1·F2(한 메서드): PG mock이 101자 `paymentKey`로 승인 성공을 돌려주면 반영 단계의 `PAYMENT.pg_tid VARCHAR(100)` 저장만 실패해 응답이 2xx가 아니고, 결제는 `PENDING`·`pg_provider` `TOSS`·`pg_attempt_token` 있음·`pg_tid` NULL·대사 예약(`reconcile_attempt_count` 0, `reconcile_next_at` 있음)으로 남으며 `PG_DB_MISMATCH` 로그가 1회 나옵니다. 이어서 본인 취소는 PG 환불 호출 없이 409 `PAYMENT_CANCEL_UNCONFIRMED`입니다. MySQL strict 모드가 전제라 `@@sql_mode`를 먼저 단언합니다 |
| `payment/PaymentUnknownResultIntegrationTest` | PG 승인 결과 불명 → 조회 U0~U8: PG 거절은 조회 0회·결제 `FAILED`(U0), 결과 불명(`UNKNOWN`·`NO_RESPONSE`·`CONCURRENT_REQUEST`·`ALREADY_PROCESSED`) 후 조회 승인이면 200·결제 `COMPLETED`·주문 `CONFIRMED`·거래기록 1행(U1), 조회 미승인이면 400 `PAYMENT_APPROVAL_FAILED`·결제 `FAILED`(U2), 조회도 불명이면 503 `PAYMENT_APPROVAL_UNCONFIRMED`·결제 `PENDING`·대사 예약(`reconcile_next_at`이 now+9~11분)이고 원래 실패가 `UNKNOWN`이면 시도 토큰 폐기(U3, 이어서 본인 취소 409 `PAYMENT_CANCEL_UNCONFIRMED`·PG 취소 0회)·그 밖이면 유지(U4), 같은 paymentKey 재승인의 멱등키는 U3 경로면 다르고(U5) U4 경로면 같음(U6), 조회 승인 금액 불일치는 503·DB 불변·`PG_DB_MISMATCH` 1회(U7), 승인 대기 중 주문 취소(PG mock `Answer` 안에서 JDBC)는 503·결제 `COMPLETED`·주문 `CANCELLED`(환불 필요)·거래기록 1행·`PG_DB_MISMATCH` 1회(U8). U2~U4의 거래기록 0행은 실패 스텁 `detail` null의 결과입니다. 대사는 배치가 고를 상태(PENDING ∧ `pg_provider` ∧ `reconcile_next_at` 도래)로 남는 것까지만 단언하고 배치 실행은 다루지 않습니다 |
| `reservation/ReservationCancelAuthzIntegrationTest` | 예약 취소 `PATCH /api/reservations/v1/{id}/cancel` R8·R9: 남의 예약은 403 `RESERVATION_ACCESS_DENIED`이고 예약·슬롯 불변, 예약자 취소는 `CANCELED`와 슬롯 1건 반납. 점주 거절 쪽 R1~R7(다른 앱 토큰 401, 역할 부족·남의 매장 403, 남의 매장 예약 404)은 ceo-api의 `ReservationRejectAuthzIntegrationTest` |
| `payment/PaymentCreateConcurrencyIntegrationTest` | 결제 생성 `POST /api/payments/v1` 중복 N0~N2: 같은 주문 순차 2회는 200(결제 id) 다음 409 `PAYMENT_ALREADY_IN_PROGRESS`·결제 행 1개(N0), 테스트가 별도 JDBC 커넥션(`openAppUserConnection`, autocommit off)으로 그 주문의 `PAYMENT` 행을 INSERT만 하고 커밋하지 않은 채 HTTP 요청을 보내 `existsByOrderId`를 통과시키고, 요청이 INSERT 잠금 대기에 들어간 것(`information_schema.INNODB_TRX`의 `trx_state = 'LOCK WAIT'`, `PROCESS` 권한이 필요해 `openRootConnection`으로 폴링)을 확인한 뒤 커밋하면 요청은 500이 아니라 409(N1 — UNIQUE 충돌 번역의 결정적 재현, `PaymentPersistenceAdapter#saveImmediately`나 `PaymentConfirmationService#open`의 catch를 떼면 500으로 실패), 실제 동시 2요청은 상태가 정확히 {200, 409}이고 결제 행 1개(N2, 확률적). 미커밋 커넥션은 `finally`에서 rollback·close해야 다음 테스트의 공통 `DELETE FROM PAYMENT`가 잠금 대기에 막히지 않습니다. 결정은 [결정 0096](../../docs/domain/payment.md#decision-0096) |
| `payment/PaymentConfirmAbandonedCancelRaceIntegrationTest` | 미결제 주문 자동 취소 배치와 결제 승인의 경합 W1~W4. batch 코드를 이 컨텍스트에 띄울 수 없어 테스트가 별도 JDBC 커넥션(`openAppUserConnection`, autocommit off)으로 **배치 대역**을 수행한다([결정 0099](../AGENTS.md#decision-0099)). 대역은 `AbandonedOrderCancelService#cancelAbandonedOrder`의 잠금 순서·갱신 컬럼(결제 `FOR UPDATE`(order_id) → 주문 `FOR UPDATE` → 결제 `PENDING`→`FAILED`·주문 `CANCELLED`)을 1:1로 흉내 내며, 원본이 바뀌면 대역도 함께 고친다. 배치가 먼저 커밋되면 400 `PAYMENT_NOT_PENDING_APPROVAL`·PG 0회(W1). 배치가 잠금을 쥔 사이 도착한 승인은 `recordPgAttempt`의 결제 행 잠금에서 대기하고(`INNODB_TRX` LOCK WAIT 관측), 대역이 커밋되면 400 `PAYMENT_NOT_PENDING_APPROVAL`·PG 0회·`pg_provider`·`pg_attempt_token`·`reconcile_next_at` 모두 NULL(W2 — `recordPgAttempt`의 잠금 조회를 일반 조회로 바꾸면 `PAYMENT_INVALID_ORDER_STATUS`로 실패함을 반증 확인함). 잠금만 쥐었다 커밋하면 200·결제 `COMPLETED`·주문 `CONFIRMED`(W3, W2의 허용 대조). W4는 배치 경합이 아니라 **늦은 승인 반영 거절**을 확인한다 — PG 승인 호출 중(mock `Answer` 안) 다른 경로가 결제 `FAILED`·주문 `CANCELLED`를 커밋하고(배치 자동 취소는 이때 `pg_provider`가 이미 있어 대상 조회·재판정에서 건너뛰므로 이 상태를 만들지 않는다. 대역 SQL만 빌려 쓴다) 승인 성공이 오면 400 `PAYMENT_INVALID_ORDER_STATUS`, 결제 `FAILED`·주문 `CANCELLED` 그대로, 거래기록 0행, `PG_DB_MISMATCH` 2회(`PaymentConfirmationService#applyPgConfirmation` 1회 + `PgPaymentConfirmService#applyApproval` catch 1회 — W4, [결정 0068](../../docs/domain/order.md#decision-0068)의 늦은 승인 거절). 반대 방향(승인 시도가 먼저 잠금을 쥠)은 batch-module의 `AbandonedOrderCancelRaceIntegrationTest` A3. 미커밋 대역 커넥션은 `finally`에서 rollback·close한다 |
| `payment/PaymentOnSiteCompleteCancelRaceIntegrationTest` | 점주 현장결제 완료와 회원 취소 `POST /api/payments/v1/{id}/cancel`의 경합 G1·G1 대조. 점주 완료 코드는 ceo 앱에 있어 이 컨텍스트에 띄울 수 없으므로 테스트가 별도 JDBC 커넥션(`openAppUserConnection`, autocommit off)으로 **점주 완료 대역**을 수행한다. 대역은 `PaymentConfirmationService#completeOnSitePayment`와 커밋 후 리스너 `PaymentEventListener#onPaymentCompleted`의 적립을 한 트랜잭션으로 흉내 낸다: 결제 `FOR UPDATE`(id) → 주문 `FOR UPDATE` → 결제 `COMPLETED`·`approved_at` → 주문 `CONFIRMED`·`earned_point = 1000` → `POINT` +1,000·`EARNED` 이력 → `PAYMENT_BENEFIT_SETTLEMENT` `ON_SITE_EARN` 행을 **`COMPLETED`**로 INSERT. 원본의 잠금 순서·갱신 컬럼이 바뀌면 대역도 함께 고친다. 적립 행을 `COMPLETED`로 넣는 이유: `PENDING`이면 취소 정산이 "적립 전"으로 보고 적립 행을 `VOIDED`로 닫아(batch S4 경로) 회수 이력이 0행이 되므로 이 테스트가 보려는 회수 분기를 타지 않는다. G1: 대역이 미커밋인 사이 회원 취소는 `applyCancellation`의 결제 행 잠금에서 대기하고(`LockWaits`로 LOCK WAIT 관측), 대역 커밋 뒤 재판정(주문 `CONFIRMED` → `SUCCESS`)을 통과해 200 `SUCCESS`, 결제·주문 `CANCELLED`, 적립 1행·회수(사유 "결제 취소 적립금 회수") 1행, 잔액은 시드 0 그대로(순합 0), `CANCELLATION` 정산 `COMPLETED`, PG 취소 0회(`pg_provider` null). G1 대조: 대역이 잠금만 쥐고 아무것도 바꾸지 않고 커밋하면 취소는 200 `SUCCESS`이고 회수 이력 0행 — "회수 1행"이 다른 이유로 생기는 거짓 통과를 막는다. 완료 쪽 재판정(이미 취소된 결제의 완료 거절)은 ceo-api `PaymentOnSiteCompleteIntegrationTest` O7이 순차로 보완한다. 대역은 완료 트랜잭션과 적립 리스너 트랜잭션을 하나로 묶으므로, "완료 커밋 후 ~ 적립 리스너 전" 틈에 취소가 끼어드는 경합은 범위 밖이다(그 상태의 취소 정산이 적립 행을 `VOIDED`로 닫는 경로는 batch S4가 순차로 확인) |
| `payment/PaymentConfirmWithdrawalRaceIntegrationTest` | 회원 탈퇴와 결제 승인의 경합 R1~R3. 탈퇴 경로 대신 테스트의 별도 JDBC 커넥션(`openAppUserConnection`, autocommit off)이 **탈퇴 대역**(회원 `FOR UPDATE` → `member_status='DELETED'`)을 수행한다([결정 0099](../AGENTS.md#decision-0099)). 토큰 발급 뒤 탈퇴가 커밋된 회원의 승인은 409 `PAYMENT_MEMBER_WITHDRAWN`·PG `confirmPayment` 0회·결제 `PENDING`에 `pg_provider`·`pg_attempt_token`·`reconcile_next_at` 모두 NULL(R1). 대역이 회원 잠금을 쥔 사이 도착한 승인은 `PaymentConfirmationExecutor#recordPgAttemptInNewTx`의 회원 행 잠금에서 대기하고(`LockWaits.awaitLockWait`), 대역 커밋 뒤 R1과 같은 409·PG 0회(R2 — 승인 쪽 회원 잠금이 빠지면 대기가 없어 `awaitLockWait`가 시간 초과로 실패한다). 대역이 롤백하면 200·PG 1회·결제 `COMPLETED`·주문 `CONFIRMED`(R3, 허용 대조). [결정 0112](../../docs/domain/member.md#decision-0112) |
| `member/MemberWithdrawalIntegrationTest` | 회원 탈퇴 `DELETE /api/members/v1/me` V1~V3: `PENDING`·`CONFIRMED`·`PREPARING` 주문이 있으면(V1, `@ParameterizedTest`) 또는 `is_deleted=1`인 `PENDING` 주문만 있어도(V2) 409 `WITHDRAWAL_ORDER_IN_PROGRESS`·회원 `ACTIVE`·`MEMBER_WITHDRAWAL` 0행. `COMPLETED`·`CANCELLED` 주문만 있으면 200·`DELETED`·탈퇴 이력 1행(V3, 허용 대조). [결정 0112](../../docs/domain/member.md#decision-0112) |
| `reservation/ReservationCapacityConcurrencyIntegrationTest` | 예약 정원 B1~B7(`ReservationCreateUseCase` 직접 호출): 남은 1자리에 5명 동시 예약은 1건만 성공하고 4건은 409 `RESERVATION_SLOT_FULL`(슬롯 예약 수 = 정원), 남은 3자리에 3명 동시 예약은 낙관적 락 충돌이 `ReservationCreateService`의 재시도로 흡수돼 3건 모두 성공, 같은 회원·가게·날짜의 두 번째 예약은 409 `DUPLICATE_RESERVATION`이고 다른 날은 허용(대조). 예약일은 `LocalDate.now(Asia/Seoul).plusDays(7)` 상대 날짜입니다. 충돌 횟수는 타이밍에 따라 0일 수 있어 B2는 재시도 로그를 단언하지 않습니다. 같은 날 동시 중복 B4~B7: 같은 회원이 같은 가게·같은 날 서로 다른 시각 5개에 동시 예약하면 1건만 성공하고 4건은 409 `DUPLICATE_RESERVATION`, 5개 슬롯 예약 수 합 = 1(패자의 슬롯 차감 롤백), 같은 시각 3회 동시 예약은 1건 성공·2건 409 `DUPLICATE_RESERVATION`(회귀 가드), 같은 날 CANCELED·REJECTED 예약이 있어도 새 예약은 성공(살아 있는 예약 1행), DB 수준 매트릭스(`jdbc` 직접 INSERT) — PENDING이 있을 때 PENDING·CONFIRMED·COMPLETED 두 번째 행은 `DuplicateKeyException`, CANCELED·REJECTED는 허용, CANCELED 2건 공존 허용. B7의 상태 목록이 `RESERVATION.blocking_flag` 생성 컬럼과 `ReservationStatus.blockingStatuses()`의 일치를 지킵니다(`backend/infrastructure/jpa/AGENTS.md`의 봉인 항목) |
| `reservation/ReservationTransitionConcurrencyIntegrationTest` | 예약 상태 전이 경합 W-R1: 예약자가 `PENDING` 예약 취소 `PATCH /api/reservations/v1/{id}/cancel`을 시작 래치로 동시에 2번 보내면 200 1건 + 409 `RESERVATION_ALREADY_CANCELED` 1건이고, 예약 `CANCELED`·슬롯 예약 수는 1회만 반납돼 0. 예약 행 비관적 락(`ReservationLoadPort#findByIdForUpdate`)의 web 쪽 증명이다. 동시 실행만 만드는 확률적 검사라 한 번의 통과가 두 순서 모두의 안전을 증명하지는 않으며, 결정적 증거는 ceo-api C-R2와 jpa `ReservationConcurrencyIntegrationTest` (1)이 맡는다([결정 0108](../../docs/domain/reservation.md#decision-0108)) |

- **컨테이너는 싱글턴입니다.** `IntegrationTestSupport`의 static 블록에서 `start()`만 하고 `@Testcontainers`/`@Container`는 쓰지 않습니다. `@Container static`은 테스트 클래스가 끝날 때마다 컨테이너를 멈추는데, Spring이 캐시한 컨텍스트는 옛 포트를 쥐고 있어 다음 클래스에서 연결이 끊깁니다. `@ServiceConnection`은 `@Testcontainers` 없이도 상위 클래스의 static 컨테이너 필드를 찾습니다.
- **앱당 컨텍스트는 1개입니다.** `@MockBean`·`@SpyBean`·프로퍼티는 `IntegrationTestSupport`에서만 선언합니다. 하위 테스트 클래스에 `@MockBean`·`@SpyBean`·`@TestPropertySource`·`@DirtiesContext`를 붙이면 Spring이 컨텍스트를 하나 더 만들고, 같은 컨테이너에 `spring.sql.init`이 다시 돌아 `schema.sql`의 `CREATE TABLE`(`IF NOT EXISTS` 없음)이 "Table already exists"로 실패합니다. 대체 빈이 더 필요하면 기반 클래스를 고칩니다.
- **테스트 클래스·메서드에 `@Transactional`을 붙이지 않습니다.** 결제 승인·취소 실행기는 단계마다 트랜잭션을 끊고 그 사이에 PG를 호출하며, `PaymentEventListener`는 커밋 후(`AFTER_COMMIT`) `REQUIRES_NEW`로 동작합니다. 테스트가 한 트랜잭션으로 감싸면 커밋이 일어나지 않아 이 흐름이 재현되지 않습니다.
- **프로필은 `integration`입니다(`src/test/resources/application-integration.yml`).** `test` 프로필을 쓰지 않습니다 — 통합 테스트는 반드시 실제 `backend/schema.sql`(`spring.sql.init.schema-locations: file:${tastyhouse.schema}`, Gradle `integrationTest` 태스크가 넘기는 시스템 프로퍼티)과 `ddl-auto: validate`로 띄웁니다. 엔티티와 `schema.sql`이 어긋나면 기동이 실패합니다.
- **로컬 DB에 붙지 않는 보장은 `@ServiceConnection`입니다.** yml의 `DB_URL`·`DB_USERNAME`·`DB_PASSWORD`는 `application-mysql.yml` placeholder 해석용 더미이고, datasource·Redis 접속 정보는 컨테이너 값이 우선합니다. IDE에서 리포 루트를 작업 디렉터리로 실행해 `backend/.env`가 로드돼도 마찬가지입니다.
- yml의 나머지 더미 값: `JWT_SECRET_WEB`(Base64 256bit 이상)·`TOSS_SECRET_KEY`·`MAIL_SENDER_ADDRESS`·`SMS_SENDER_NUMBER`·`GMAIL_*`·`SOLAPI_*`·소셜 OAuth 4종(`KAKAO_*`·`NAVER_*`·`APPLE_*`·`FACEBOOK_*` — 벤더 record가 빈 값을 거부하므로 비어 있지 않은 더미)·`FIREBASE_STORAGE_BUCKET`, `file.provider: none`.

**대체 빈**

| 빈 | 이유 |
|---|---|
| `@MockBean FileStoragePort` | `file.provider: none`이면 Firebase 구현(`FirebaseFileStorage`·`FirebaseStorageConfig`, 둘 다 `@ConditionalOnProperty(havingValue = "firebase")`)이 등록되지 않아 구현 빈이 0개가 되고, mock이 그 자리를 채웁니다. 서비스 계정 키 없이 기동하기 위한 것입니다. |
| `@MockBean PgPaymentGatewayPort` | 실제 구현은 `application-core`의 `PgPaymentGatewayRouter` 하나뿐이고 토스 API를 호출합니다. 테스트가 시나리오별로 결과를 지정합니다. |
| `@SpyBean(name = "kakaoOAuthClient") SocialOAuthClientPort` | 소셜 가입이 카카오를 실제로 호출하지 않게 `fetchProfile`을 바꿉니다. mock이 아니라 spy인 이유는 `SocialOAuthClientRouter`가 기동할 때 `provider()`의 실제 값을 읽기 때문입니다. 스텁은 `willReturn(...).given(kakaoOAuthClient).fetchProfile(any())`로 씁니다 — `given(kakaoOAuthClient.fetchProfile(...))`은 스텁하는 순간 실제 카카오를 호출합니다. |

- **PG mock 기본 스텁**: 매 테스트 전 `reset` 후 `supports(any())`를 `true`로 둡니다. Mockito 기본값 `false`로 두면 승인은 `PgPaymentConfirmService#confirmPgPayment`에서 `PG_PROVIDER_UNSUPPORTED`로 끝나고, 취소는 `PaymentCancellationProcessor#cancel`이 `pgCancelRequired() && supports(...)`로 판정하므로 **PG 취소를 조용히 건너뛰고 DB만 취소**합니다. 그러면 "환불 호출 없음"이 가짜 결함으로 보입니다.
- **정리 방식**: 공통 `@BeforeEach`가 `CLEANUP_TABLES` 목록(결제 `TOSS_PAYMENT_RECORD`·`PAYMENT_BENEFIT_SETTLEMENT`·`PAYMENT_REFUND`·`PAYMENT`, 주문 `ORDERS`·`ORDER_PRODUCT`·`ORDER_PRODUCT_OPTION`, 포인트 `POINT`·`POINT_HISTORY`, 쿠폰 `COUPON`·`MEMBER_COUPON`, 상품 `PRODUCT`·`PRODUCT_PRICE`·`PRODUCT_OPTION_GROUP`·`PRODUCT_OPTION`·`PRODUCT_OPTION_GROUP_LINK`, 예약 `RESERVATION`·`RESERVATION_SLOT`, 가게 `SHOP`·`SHOP_ORDER_METHOD`·`SHOP_BUSINESS_HOUR`·`SHOP_BREAK_TIME`·`SHOP_SUSPENSION`, 회원 `MEMBER`·`MEMBER_SOCIAL_ACCOUNT`)의 행을 `DELETE`합니다. `schema.sql`에 FK가 없어 삭제 순서는 상관없습니다. 시나리오가 새 테이블에 쓰면 그 테이블을 `IntegrationFixtures`의 정리 대상에 추가합니다.
- **결제 승인 동시성(P5)은 두 번째 응답을 단언하지 않습니다.** 두 요청이 모두 `recordPgAttempt`(결제 행 잠금)를 PENDING 상태에서 통과하면 둘 다 PG `confirmPayment`를 호출하고, 늦은 쪽은 `PaymentConfirmationService#applyPgConfirmation`의 `isAlreadyAppliedApproval`(같은 paymentKey 멱등)로 200을 받습니다. 첫 반영이 먼저 끝나면 두 번째는 400 `PAYMENT_NOT_PENDING_APPROVAL`이고 PG는 1회입니다. 어느 쪽이든 결제·주문·`TOSS_PAYMENT_RECORD`가 한 번만 반영된다는 것만 단언하고, PG 호출 횟수는 로그로만 남깁니다. PG를 2회 불러도 두 호출의 멱등키(`confirmPayment`의 마지막 인자)가 같은지를 단언합니다 — 호출 횟수는 줄지 않고 토스가 같은 키를 한 번만 처리하는 것이 설계이기 때문입니다([결정 0087](../../docs/domain/payment.md#decision-0087)). 이 개발 환경에서는 `[200, 200]`·PG 2회가 관측됐습니다.
- **동시 취소(D1)는 PG 취소 호출 1회를 단언합니다(리스 선점).** `cancelPayment` stub은 두 호출 모두 성공으로 두어, 두 번째 호출을 막는 것이 stub이 아니라 `PaymentCancellationProcessor`의 선점([결정 0095](../../docs/domain/payment.md#decision-0095))임을 보입니다. 사전 판정은 잠금 없는 readOnly라 두 요청이 모두 통과할 수 있고, 그때는 `PaymentCancellationExecutor#claimInNewTx`의 조건부 UPDATE를 한 요청만 얻습니다. 늦은 요청이 승자의 반영 커밋 뒤에 도착하면 선점 전에 사전 판정에서 `ALREADY_CANCELLED`로 끝나므로, D1은 결과 조합을 단언할 뿐 선점이 두 번째 PG 호출을 막는다는 결정론적 증거는 아닙니다. 그 증거는 D1a입니다. 결과는 `SUCCESS` 1건과 {`ALREADY_CANCELLED` 값 또는 409 `PAYMENT_CANCEL_UNCONFIRMED` 예외} 1건이고 혜택 복원·정산도 한 번만 반영됩니다. 승자의 PG 호출 도중 겹치는 경우(D1a)는 `cancelPayment` stub 안의 래치로 시점을 고정합니다. 리스 상태 시드(D1b·D1c)는 `IntegrationFixtures#setCancelClaimedUntil`(jdbc UPDATE)로 `cancel_claimed_until`을 직접 넣습니다.
- **주문 시드는 실행 시각에 의존하지 않아야 합니다.** `OrderPlacementService#place`는 `LocalDateTime.now()`로 가게가 주문을 받는지 판정하고, 주입할 Clock 빈이 없습니다. 시각에 걸리는 시드를 넣으면 새벽이나 휴일에만 실패하는 테스트가 됩니다.
  - `SHOP_BUSINESS_HOUR` 행은 넣지 않습니다. `ShopOperatingStatusCalculator#isWithinBusinessHours`는 영업시간 행이 없으면 영업 중으로 봅니다. **예약주문 시나리오만 예외입니다.** 슬롯 계산은 영업시간 행이 없으면 빈 목록을 주므로 `DAILY` 24시간 행을 넣고, 휴게·임시중지는 고정 시각이 아니라 지금이나 조회한 수령 시각을 기준으로 한 상대값으로 넣습니다.
  - `SHOP_ORDER_METHOD`의 `TAKEOUT` 행은 필수입니다. 없으면 `SHOP_ORDER_METHOD_NOT_SUPPORTED`로 거절됩니다. 포장만 쓰는 이유는 배달 지역·배달팁 판정을 피하기 위해서입니다.
  - 쿠폰 사용 기간은 1년 전~1년 후입니다. `MEMBER_COUPON`은 (회원, 쿠폰)이 유니크라 한 회원에게 쿠폰 2장을 주려면 `COUPON`도 2행이 필요합니다.
- **주문 동시성(C1~C3)은 MockMvc가 아니라 `OrderCreateUseCase` 빈을 2스레드에서 직접 호출합니다.** 트랜잭션·잠금은 운영과 같고 시작 래치로 시점을 맞추기 쉽습니다. 실패 예외의 코드는 `ErrorResponses.resolve`(`com.tastyhouse.application.shared.error`)로 읽습니다 — 이 모듈은 테스트에서도 `domain`이 컴파일 클래스패스에 없어 `DomainException`을 import할 수 없습니다. 교착이 나면 MySQL이 한쪽을 즉시 롤백해 기대 코드가 없는 예외로 실패하고, 잠금 대기가 풀리지 않으면 10초 상한의 `TimeoutException`으로 실패합니다.
  - 시작 래치 하나로 겹침을 만드는 확률적 검사입니다. 현재 코드의 통과는 결정적이지만, 잠금이 빠졌을 때 한 번의 실행으로 반드시 실패한다는 보장은 없습니다. 반증 기준: `MemberCouponPersistenceAdapter#findByIdForUpdate`의 `setLockMode`를 떼면 C1이, `PointPersistenceAdapter#findByMemberIdForUpdate`의 `setLockMode`를 떼면 C2·C3이 실패해야 합니다.
- **PG 조회 스텁은 토스 어댑터 매핑을 따릅니다.** `TossPaymentGatewayAdapter#lookupPayment`는 `NOT_APPROVED`에 failure `REJECTED`, `UNKNOWN`에 failure `UNKNOWN`을 싣습니다. `NOT_APPROVED`에 다른 failure를 넣으면 `PaymentConfirmationService#failPgConfirmation`이 결제를 `FAILED`로 바꾸지 않아 가짜 결함이 됩니다. `PgLookupResults`를 씁니다.
- **결과 불명 재시도의 멱등키 단언(U5·U6)은 1·2차 요청의 paymentKey가 같다는 전제입니다.** 멱등키는 `PgConfirmAttempt#idempotencyKeyFor(paymentKey)` = `UUID(token + ":" + paymentKey)`라, paymentKey가 다르면 토큰 유지 여부와 무관하게 키가 달라져 U6은 거짓 실패, U5는 거짓 통과가 됩니다.
- **PG 성공 스텁은 `TossPaymentDetail`을 null이 아니게 채웁니다.** `detail`이 null이면 `recordTossDetail`이 거래기록을 남기지 않아 "거래기록 1행" 단언이 거짓으로 실패합니다.
- **결제 취소는 판정 결과를 예외가 아니라 200 응답의 `data.code`로 돌려줍니다.** 이미 취소된 결제를 다시 취소해도 HTTP 200이고 `data.code`가 `ALREADY_CANCELLED`입니다(`PaymentCancellationService#resolveCancelCode`). 상태 코드만 단언하면 거절된 취소를 성공으로 읽으므로 `data.code`와 DB를 함께 단언합니다. 소유권 위반은 예외라 403입니다.
- **취소 복원은 응답 시점에 끝나 있습니다.** `PaymentEventListener#onPaymentCancelled`가 커밋 후 같은 스레드에서 동기로 돌기 때문에 폴링하지 않습니다. 리스너를 비동기로 바꾸면 X1·X2·X4의 복원 단언이 응답 직후에 깨질 수 있습니다.
- **토큰**: `Authentication`의 principal을 `MemberUserDetails`(이 앱의 `JwtPrincipal` 구현)로 만들어야 principal id claim이 채워집니다.

## Dependencies

### Internal
- `application` (implementation) — 코어(공유 도메인 서비스·`port.out` 계약·리스너).
- `web-application` (implementation, 앱 마커 제거로 추가) — web 전용 UseCase 인바운드 포트(컨트롤러가 주입)·Command·서비스·web 전용 SPI 포트. **다른 앱의 application 모듈을 추가하지 않는다** — 필터 없는 스캔이라 그 앱의 빈이 전부 뜬다(`ApplicationModuleClasspathTest`가 막는다)
- `infrastructure:persistence` (**`runtimeOnly`**): 소스 import는 0건이고, 부트스트랩의 컴파일 타임 참조도 없다. 부트스트랩 `ModuleScanConfig`의 `"com.tastyhouse.infrastructure"` 문자열 스캔이 등록하므로 `runtimeOnly`가 그대로 유지된다. 은닉은 의존 스코프가 아니라 ArchUnit(`LayerRulesTest`)이 담당하고, 컴파일 타임 은닉도 `runtimeOnly`가 실제로 보장한다
- `infrastructure:mybatis` (**runtimeOnly**, notice-mybatis-legacy로 추가) — notice MyBatis 레거시 구현(쓰기 `NoticeMyBatisPersistenceAdapter`·조회 `NoticeMyBatisQueryAdapter`). 같은 포트를 jpa 모듈의 JPA 구현(`@Primary`)도 구현하므로 **이 앱에서 실제로 주입되는 것은 JPA 구현**이고, MyBatis 구현은 빈으로만 뜬다(`NoticeListQueryService`가 쓰는 `NoticeQueryPort`도 JPA). 이 의존 때문에 web-api에서도 MyBatis 자동 설정·`@MapperScan`·XML 파싱이 일어난다. persistence 조립 모듈에 넣지 않고 앱이 직접 의존하는 이유는 ceo·batch에 MyBatis를 싣지 않기 위해서다(`../infrastructure/persistence/AGENTS.md`의 "mybatis는 조립하지 않는다"). 상세는 `../infrastructure/mybatis/AGENTS.md`.
- `infrastructure:file-storage` — 파일 저장 스타터. `infrastructure:firebase`(`application`의 포트 `FileStoragePort`(`application.file.port.out`) 구현, 기본 provider)를 묶어 전이로 공급한다. **앱은 벤더 모듈을 직접 선언하지 않는다**. 코어 `infrastructure:restclient`(`RestClientConfig`만 — 예외·에러코드 없음)는 스타터가 아니라 oauth(경유 kakao/naver/apple/facebook-oauth)·pg(경유 tosspayments)·solapi를 통해 전이로 실린다
- `infrastructure:oauth` — 소셜 로그인 채널 스타터(코드 없음). 벤더 4종 `infrastructure:{kakao,naver,apple,facebook}-oauth`(`com.tastyhouse.application.auth.port.out`의 `SocialOAuthClientPort` 구현)를 `runtimeOnly`로 묶어 전이로 공급한다
- `infrastructure:pg` — 결제 PG 채널(`application-core`의 라우터 `PgPaymentGatewayRouter`(`@Service` 스캔 등록)가 `application-core`의 포트 `PgPaymentGatewayPort`를 구현 — web·admin·batch가 함께 쓰므로 코어 소유, [결정 0061](../../docs/domain/payment.md#decision-0061)). 기본 벤더 `infrastructure:tosspayments`(`application-core`의 `PgProviderGatewayPort` 구현)를 `runtimeOnly`로 묶는다
- `infrastructure:mail` — 메일 채널 스타터(코드 없음, 기본 벤더 `infrastructure:javamail` 조립). SES 전환은 이 모듈에서 한다. `MailVerificationService` 빈은 `web-application`의 `emailverification/service/`에서 `@Service`로 등록된다.
- `infrastructure:sms` — SMS 채널 스타터(코드 없음, 기본 벤더 `infrastructure:solapi` 조립). SNS 전환은 이 모듈에서 한다. `SmsVerificationService` 빈은 `web-application`의 `phoneverification/service/`에서 `@Service`로 등록된다.
- `security-module` — 공용 JWT 메커니즘·Redis 토큰 저장소
- `infrastructure:redis` (**runtimeOnly**) — rate limit 카운터(`RedisRateLimitCounter`)와 `StringRedisTemplate` 빈. 부트스트랩 `ModuleScanConfig`의 `com.tastyhouse.infrastructure` 스캔으로 등록되며 `@Import`하지 않는다(설정 클래스는 `RedisModuleConfig`). `@RateLimit`·aspect는 `api-common-module`에 있고 이 모듈에는 카운터만 있다
- `api-common-module` — `ApiResponse`·`PaginationResponse`·`PageRequest`·`FileService`
- `logging-module` — 요청/응답 로깅(p6spy 전이)
- **`domain`은 선언하지 않는다** — 이 모듈 소스에 `com.tastyhouse.domain..` import가 0건이고(`apiModuleShouldBeDomainModelFree`가 강제), `api-common-module`은 `api project(':application-core')`이고 `application`은 `domain`을 `implementation`으로만 가지므로 **이 모듈의 컴파일 클래스패스에 `domain`이 아예 없다.** domain 타입이 필요해 보이면 재선언하지 말고 application이 제공하는 대체물을 쓴다 — 에러 판정 `ErrorResponses`(`com.tastyhouse.application.shared.error`)/상수 `ApiErrorCode`(`com.tastyhouse.apicommon.exception`), 페이징 `com.tastyhouse.application.shared.port.out.page`, enum은 `*Result`의 `String`(+ `{field}Description`/`{field}DisplayName`). `domain`을 이 모듈에 선언하는 것은 표현 계층 domain 절단을 되돌리는 것이다.
- `testFixtures(project(':application-core'))` — `ApplicationLayerScanAssertions`(스캔 단정·클래스패스 단정)를 application 모듈과 공유한다. **복제하면 두 벌이 갈라지므로** test fixture로 받는다. 다른 앱의 UseCase·Command는 이 모듈의 클래스패스에 없어 컴파일 에러다.

### External — starter를 직접 선언하지 않는다
공유 모듈이 `api`로 전이 노출하므로 이 모듈은 starter 좌표를 직접 쓰지 않는다.

| 전이되는 것 | 노출 모듈 |
|---|---|
| `starter-web` · `starter-validation` · springdoc | `api-common-module` |
| `starter-security` | `security-module` |
| `starter-aop` | `logging-module` |
| jjwt-api (impl·jackson은 runtimeOnly 전이) | `security-module` → `security-core` |

"직접 쓰는 것은 직접 선언"하는 Gradle 관례와는 상충하나, 위 노출은 **의도된 계약**이라 소비 측 중복 선언을 노이즈로 판단해 걷어냈다. 공유 모듈이 노출을 `implementation`으로 좁히면 여기서 **즉시 컴파일 에러**로 드러나므로 침묵 파손은 없다.

**예외 — `spring-boot-starter-data-redis`는 직접 선언하지 않는다.** 이 앱은 Redis 타입을 참조하지 않으므로 `runtimeOnly project(':infrastructure:redis')`가 유일한 Redis 선언이다. 근거: 토큰 저장소가 포트/어댑터로 역전되어 접두사가 프로퍼티이므로 `StringRedisTemplate`을 직접 참조할 일이 없다.

**키 접두사 (불변 계약)**: 이 앱은 기본값 `""`를 쓰므로 `application.yml`에 `security.token-store.key-prefix`를 **선언하지 않는다**. 결과 키는 `rt:{username}`·`bl:{accessToken}`이다. 값을 넣으면 기존 로그인 세션이 전부 무효화된다.

**이것은 어댑터 모듈을 `implementation`으로 되돌리는 것과 다르다.** 앱이 보는 것은 `StringRedisTemplate`이라는 **라이브러리 타입**뿐이고, `infrastructure:redis`의 어댑터 클래스(`RedisRateLimitCounter` 등)는 여전히 컴파일 타임에 보이지 않는다 — 헥사고날 은닉은 그대로다. 두 판단을 섞어 "전이가 끊겼으니 모듈을 다시 `implementation`으로" 되돌리지 않는다.


<!-- MANUAL: -->

## 봉인·가드 목록

<!-- 분류 A. web-api 고유분. 3앱 공통분은 backend/AGENTS.md "계층 규칙 봉인 — api 앱 3종 공통" 참조 -->

**대상**: `backend/web-api/src/test/java/com/tastyhouse/webapi/architecture/LayerRulesTest.java`

이 파일의 규칙 대부분은 admin-api·ceo-api와 동일하며, 그 공통분은 [backend/AGENTS.md](../AGENTS.md)의 "계층 규칙 봉인 — api 앱 3종 공통"에 있다. **아래는 web-api에만 있는 것이다.**


### `ApplicationModuleClasspathTest` — 다른 앱의 application 모듈이 클래스패스에 섞이지 않게 막는다 (앱 마커 제거)

**대상**: `backend/web-api/src/test/java/com/tastyhouse/webapi/ApplicationModuleClasspathTest.java` → `loadsOnlyOwnApplicationModule`
· 단정 본문 `backend/application-core/src/testFixtures/java/com/tastyhouse/architecture/ApplicationLayerScanAssertions.java` → `assertLoadsOnlyOwnApplicationModule(ModuleOrigin.WEB)`
· 출처 판정 `backend/application-core/src/testFixtures/java/com/tastyhouse/architecture/ModuleOrigin.java` → `of(JavaClass)`

**무엇을 확인하나**: 이 앱의 테스트 클래스패스에서 `com.tastyhouse.application` 패키지 클래스(main 출력만)를 ArchUnit으로 읽고, 각 클래스의 출처 모듈(`ModuleOrigin.of`)을 모은 집합이 **정확히 `{application-core, web-application}`**인지 본다. 클래스가 어느 모듈의 jar·클래스 디렉터리에서 왔는지로 판정하므로 모듈에 별도 표식 파일을 두지 않는다. `ModuleOrigin`은 Gradle 출력만 인정하므로 이 테스트는 Gradle로 실행한다(IntelliJ 자체 빌드 출력 `out/production`이면 예외로 실패).

**왜 막는가**: `ApplicationLayerScanConfig`는 **필터 없이** `com.tastyhouse.application`을 스캔한다. 무엇이 뜰지는 클래스패스가 정한다("클래스패스 존재 = 활성화"). 그래서 누가 이 모듈 `build.gradle`에 다른 앱의 application 모듈(예: `:admin-application`)을 실수로 추가하면, 컴파일도 기동도 성공한 채 **그 앱의 빈·권한 경계가 이 앱에 통째로 실린다.** 이 테스트가 그것을 막는다. 집합에 `web-application`이 없으면 자기 앱 모듈이 빠진 것이고, 다른 `*-application`이 있으면 다른 앱 모듈이 섞인 것이다.

| 항목 | 현재 |
|---|---|
| 다른 앱 빈이 뜨는 것을 막는 수단 | 클래스패스에 다른 앱 모듈이 없음 + 이 테스트 |
| application 계층 의존 | `implementation project(':application-core')` + `implementation project(':web-application')` |

### `ApplicationLayerScanConfigTest` — 부트스트랩 스캔 설정의 오기입·직접 선언을 막는다

**대상**: `backend/web-api/src/test/java/com/tastyhouse/webapi/ApplicationLayerScanConfigTest.java`
→ `WebApiApplication`의 static 중첩 클래스 `ApplicationLayerScanConfig`·`ModuleScanConfig`(`backend/web-api/src/main/java/com/tastyhouse/webapi/WebApiApplication.java`)의 `@ComponentScan`
· 단정 본문 `backend/application-core/src/testFixtures/java/com/tastyhouse/architecture/ApplicationLayerScanAssertions.java`

**무엇을 확인하나**: 테스트 4건이 fixture의 단정 메서드를 하나씩 부른다. 앱 테스트에는 앱마다 다른 값(부트스트랩 클래스·스캔 패키지 목록)만 두고, **단정을 바꿀 때는 fixture 하나만 고친다** — 4개 앱이 같은 단정을 복사해 두면 한 앱만 고쳐져 가드가 갈라지므로 `testFixtures(project(':application-core'))`로 공유한다.

| 테스트 | 호출 | 단정 |
|---|---|---|
| `scansApplicationLayerWithoutFilters` | `assertScansApplicationLayerWithoutFilters(WebApiApplication.class)` | 부트스트랩의 중첩 클래스 중 `@ComponentScan`/`@ComponentScans`를 가진 것이 정확히 `ApplicationLayerScanConfig`·`ModuleScanConfig` 2개 · `ApplicationLayerScanConfig`는 static `@Configuration`이고 `basePackages == {"com.tastyhouse.application"}`, `value`·`basePackageClasses` 비어 있음, `useDefaultFilters == true`, include·exclude 필터 없음 |
| `bootstrapShouldNotDeclareScanOrImportDirectly` | `assertBootstrapDoesNotDeclareScanOrImport(WebApiApplication.class)` | 부트스트랩 자체에 직접 선언된 `@ComponentScan`·`@ComponentScans`·`@Import`가 없음 · `@SpringBootApplication`의 `scanBasePackages`·`scanBasePackageClasses`가 비어 있음 |
| `scansLibraryModulesByPackageName` | `assertScansModulesWithoutFilters(WebApiApplication.class, …)` | `ModuleScanConfig`(static `@Configuration`)의 `basePackages`가 정확히 `infrastructure`·`security`·`logging`·`apicommon.ratelimit`·`apicommon.identifier`(전부 `com.tastyhouse.` 접두, 순서 포함)이고 필터 없음 · 각 패키지에서 컴포넌트가 1개 이상 발견됨 |
| `libraryModulesShouldNotSelfRegisterAsAutoConfiguration` | `assertNoTastyhouseAutoConfiguration()` | Boot `ImportCandidates`의 `AutoConfiguration.imports` 후보에 `com.tastyhouse.` 항목이 없음(imports 파일 재유입 차단) |

중첩 클래스는 단순명으로 찾으므로 이름을 바꾸거나 지우면 "must declare nested ApplicationLayerScanConfig"(또는 `ModuleScanConfig`)로 실패한다. 단정은 순수 자바 리플렉션 `getDeclaredAnnotation`으로 읽는다 — Spring `MergedAnnotations`는 `@SpringBootApplication` → `@EnableAutoConfiguration` → `@Import`를 따라가 "`@Import` 없음" 단정이 항상 실패하므로 쓰지 않는다. **스캔 목록을 바꾸면 이 테스트의 기대 목록도 함께 고친다.**

**왜 막는가**: application 계층 스캔에 필터가 생기거나 `basePackages`가 바뀌면 자기 앱 빈이 조용히 빠지거나 엉뚱한 패키지가 섞이고, `ModuleScanConfig`의 패키지 이름 하나가 틀리면 그 라이브러리 모듈의 빈이 예외 없이 사라진다. 어느 쪽도 컴파일은 통과한다. 다른 앱 모듈이 클래스패스에 섞이는 사고는 위 `ApplicationModuleClasspathTest`가 막는다.

**왜 중첩 클래스인가**: Spring Framework 6.1.5 `ConfigurationClassParser`는 직접 붙은 `@ComponentScan`을 먼저 모으고 하나라도 있으면 메타 애노테이션(`@SpringBootApplication` 안의 스캔)을 무시한다. `@SpringBootApplication` 클래스에 직접 달면 앱 자기 패키지 스캔과 Boot의 `TypeExcludeFilter`·`AutoConfigurationExcludeFilter`가 조용히 사라지므로 금지다(위 마지막 단정이 이를 막는다). 중첩 `@Configuration`은 별도 설정 클래스로 처리돼 안전하며, 부작용으로 application 클래스패스 스캔이 기동 시 2회 돌지만 빈 집합은 같다.

### `RequestIdPositiveConventionTest` — Request의 ID 필드는 `@Positive`를 단다

**대상**: `backend/web-api/src/test/java/com/tastyhouse/webapi/validation/RequestIdPositiveConventionTest.java`
→ `requestIdsUsePositive()`

`*Request` record의 `Long` 타입 `id`·`…Id` 필드와 `List<Long>` 타입 `…Ids` 필드의 원소에 `@Positive`가 있는지 검사한다. 대상이 23개보다 적게 잡히면 스캔이 깨진 것으로 보고 실패한다. 빠뜨리면 0 이하 ID가 400이 아니라 500이 된다. 규칙은 `backend/docs/conventions/api-layer.md`의 "ID 필드" 항목, 경위는 [결정 0142](../AGENTS.md#decision-0142).

### `shouldDependOnOauthSpiOnlyNotProviderPackages` — 3앱 중 web-api에만 있다

**대상**: `backend/web-api/src/test/java/com/tastyhouse/webapi/architecture/LayerRulesTest.java`
→ `shouldDependOnOauthSpiOnlyNotProviderPackages()`

소셜 로그인은 application의 SPI(`com.tastyhouse.application.auth.port.out`)만 통해 쓴다. 제공자별 패키지의 wire DTO·클라이언트 구현에 직접 의존하지 않는다.

금지 대상 제공자 패키지 4개를 FQN 문자열로 열거한다.

- `com.tastyhouse.infrastructure.kakao.oauth..`
- `com.tastyhouse.infrastructure.naver.oauth..`
- `com.tastyhouse.infrastructure.facebook.oauth..`
- `com.tastyhouse.infrastructure.apple.oauth..`

소유 모듈이 external-api → `infrastructure:external` → `infrastructure:oauth`로 바뀌는 동안에는 자바 패키지가 불변(`com.tastyhouse.external.oauth.{kakao,naver,facebook,apple}`)이라 규칙은 그대로 유효했다. 채널·벤더 분할(2026-09-27)로 벤더 4모듈이 생기며 패키지가 `com.tastyhouse.external.{vendor}.oauth`로 바뀌었고, 그때 이 목록을 새 패키지로 교체했다. 이어서 infrastructure 패키지 루트 통일로 패키지가 `com.tastyhouse.infrastructure.{vendor}.oauth`가 되어 목록을 다시 교체했다(위 4줄). 반대로 **패키지를 바꾸면 이 규칙은 실패하는 대신 조용히 대상을 잃으므로, 제공자 패키지를 옮길 때는 이 목록을 함께 고친다.**

**이 규칙을 admin-api·ceo-api에 복제하지 않는다** — 두 앱에는 소셜 로그인이 없어 대상 0건으로 **공허하게 통과**하기 때문이다.

### `seedersShouldDependOnUseCasesOnly`는 이 모듈에 두지 않는다

web-api에는 시더가 없어 대상 0건이므로(**공허 통과 회피**) admin-api·ceo-api에만 있는 규칙이다.

### 이하 — 챕터 06에서 코드 주석으로부터 이관된 가드

<!-- 분류 A. 원문 주석은 챕터 06에서 제거됐으므로 이 절이 그 금지 지시의 유일한 소재지다 -->

### `keyPrefix = "rate_limit:email_verification"` — 도메인 개명(email→mail)에 맞춰 바꾸지 않는다

**대상**: `backend/web-api/src/main/java/com/tastyhouse/webapi/emailverification/adapter/in/web/MailVerificationApiController.java`
→ `sendVerificationCode()`의 `@RateLimit(keyPrefix = ...)`

`keyPrefix`는 Redis 카운터 키다. 패키지·클래스가 `email`에서 `mail`로 개명됐어도 이 문자열은 **바꾸지 않는다** — 바꾸는 순간 기존 카운터가 통째로 버려져 배포 시점에 발송 한도가 전원 리셋된다(브루트포스 한도 초기화). `sms` 쪽은 원래부터 `rate_limit:sms_verification`이라 두 접두어가 대칭이 아닌 것이 **정상**이며, 대칭을 맞추려는 교정 대상이 아니다.

### 인증번호 확인 `keyPrefix` 3개 — 개명하지 않고, 메일 2경로는 같은 값을 공유한다

**대상**: `backend/web-api/src/main/java/com/tastyhouse/webapi/phoneverification/adapter/in/web/SmsVerificationApiController.java` → `confirmVerificationCode()`의 `@RateLimit(keyPrefix = "rate_limit:sms_verification_confirm")`, `backend/web-api/src/main/java/com/tastyhouse/webapi/emailverification/adapter/in/web/MailVerificationApiController.java` → `confirmVerificationCode()`의 `@RateLimit(keyPrefix = "rate_limit:email_verification_confirm")`, `backend/web-api/src/main/java/com/tastyhouse/webapi/auth/adapter/in/web/AuthPasswordResetApiController.java` → `verifyPasswordReset()`의 `@RateLimit(keyPrefix = "rate_limit:email_verification_confirm")`

인증번호 무차별 대입을 막는 확인 요청 제한(5분 10회, FIELD 키)이다. 위 발송 prefix와 같은 이유로 **문자열을 바꾸지 않는다** — 바꾸면 배포 시점에 확인 한도가 전원 리셋된다. 메일 쪽 prefix의 `email`은 발송 prefix(`rate_limit:email_verification`)와 짝을 맞춘 Redis 키 문자열이라 `Mail*` 채널 어휘 규칙과 무관하다.

**메일 확인(`email`)과 비밀번호 재설정 확인(`username`)은 같은 prefix를 써야 한다.** 둘 다 같은 이메일의 같은 `MAIL_VERIFICATION` 행을 대조하므로, prefix가 갈라지면 두 엔드포인트를 번갈아 써서 한도를 두 배로 쓸 수 있다. `email`과 `username`은 같은 이메일 문자열이라 Redis 키(`rate_limit:email_verification_confirm:{이메일}`)가 일치한다. 한쪽만 고치지 않는다([결정 0079](../../docs/domain/phoneverification.md#decision-0079)).
### `ShopOrderMethodItemResponse.code` / `.name` — wire 계약이므로 개명하지 않는다

**대상**: `backend/web-api/src/main/java/com/tastyhouse/webapi/shop/adapter/in/web/response/ShopOrderMethodItemResponse.java`
→ `code`, `name`

프론트가 이미 소비 중인 wire 계약이라 `orderMethod`/`orderMethodName`으로 **개명하지 않는다**. 주문가능 여부 3필드와 예약주문 가능 여부 `scheduledOrderable`은 additive로 추가된 것이다(기존 필드를 건드리지 않은 확장).
### `ProductReviewsByRatingPageResponse` — 공용 `PaginationResponse<T>`로 대체하지 않는다

**대상**: `backend/web-api/src/main/java/com/tastyhouse/webapi/product/adapter/in/web/response/ProductReviewsByRatingPageResponse.java`
→ 타입 전체

4필드 표준 페이징 래퍼가 아니라 중첩 `response`와 `totalElements`만 갖는 자체 형태다. "페이징은 공용 제네릭을 쓴다"는 모듈 규칙의 **예외로 봉인**한다 — 표준 형태로 바꾸면 응답 JSON이 달라져 클라이언트가 깨진다.
### `PublicPaths` 등록을 빠뜨리면 비로그인 손님에게 401이 나간다 — 경로 변경 시 목록을 함께 고친다

**대상**: 아래 4개 컨트롤러 (공통 가드 1건으로 묶어 기재)

- `backend/web-api/src/main/java/com/tastyhouse/webapi/shop/adapter/in/web/ShopOrderNoticeApiController.java` → 타입
- `backend/web-api/src/main/java/com/tastyhouse/webapi/shop/adapter/in/web/ShopOriginInfoApiController.java` → 타입
- `backend/web-api/src/main/java/com/tastyhouse/webapi/shop/adapter/in/web/ShopPriceBadgeApiController.java` → 타입
- `backend/web-api/src/main/java/com/tastyhouse/webapi/shop/adapter/in/web/ShopMenuCollectionImageApiController.java` → 타입

주문안내·원산지·매장가격 뱃지·메뉴모음컷은 로그인 없이 가게를 둘러보는 손님도 봐야 하는 정보이므로 `PublicPaths.GET_PATTERNS`에 등록돼 있다(`/api/shops/v1/*/order-notice`, `/api/shops/v1/*/origin`, `/api/shops/v1/*/price-badges`). **이 컨트롤러를 옮기거나 경로를 바꿀 때는 `PublicPaths` 목록을 반드시 함께 고친다** — 등록을 빠뜨려도 컴파일·테스트는 통과하고, 비로그인 손님에게 401이 나가면서 메뉴판 최상단·원산지 영역·뱃지가 통째로 비는 형태로만 드러난다. 원산지는 법령이 요구하는 표시 정보라 특히 그렇다.

등록 위치는 HTTP 메서드로 정한다. 공개 조회는 `GET_PATTERNS`, 공개 쓰기는 `POST_PATTERNS`(현재 `/api/products/v1/batch`뿐), 메서드와 무관하게 여는 경로는 `PATTERNS`(인증·본인확인·제휴 문의)다. 쓰기 API를 공개 패턴에 걸면 `PublicPathsTest`가 실패한다(`backend/AGENTS.md`의 "공개 경로·Swagger 가드" 항목).
### `Request` record → `Command` 변환은 반드시 이름 기반 접근자로 짚어 넘긴다

**대상**: 아래 record들의 `toCommand(...)` (공통 가드 1건)

- `member/.../request/MemberDeliveryAddressCreateRequest.java` → `toCommand(Long)`
- `member/.../request/MemberDeliveryAddressUpdateRequest.java` → `toCommand(Long, Long)`
- `member/.../request/UpdatePasswordRequest.java` → `toCommand(Long)`
- `member/.../request/UpdatePersonalInfoRequest.java` → `toCommand(Long)`
- `order/.../request/OrderCreateRequest.java` → `toCommand(Long)`
- `payment/.../request/RefundRequest.java` → `toCommand(Long, Long)`
- `payment/.../request/TossPaymentConfirmApiRequest.java` → `toCommand(Long)`
- `review/.../request/ReplyCreateRequest.java` → `toCommand(Long, Long)`
- `review/.../request/ReviewCreateRequest.java` → `toCommand(Long)`
- `review/.../request/ReviewUpdateRequest.java` → `toCommand(Long, Long)`
- `reservation/.../request/ReservationCreateRequest.java` → `toCommand(Long)`

(경로 접두사는 모두 `backend/web-api/src/main/java/com/tastyhouse/webapi/`)

같은 타입의 값이 연달아 선언돼 있어 **위치 기반 전달은 조용히 뒤바뀐다.** 컴파일러가 잡지 못하고 런타임에도 예외가 나지 않으므로 위치 기반 조립으로 바꾸지 않는다. 구체적 피해는 각각 다르다.

- 주소 `String` 4개 + 좌표 `BigDecimal` 2개 — 위경도가 뒤바뀌면 배달팁이 엉뚱하게 산출된다
- `UpdatePasswordRequest` — 두 `String`이 뒤바뀌어도 확인값 일치 검사는 **대칭이라 그대로 통과한다**
- `ReplyCreateRequest` — `memberId`·`commentId`·`replyToMemberId` 세 `Long`이 연달아 있어 작성자와 답글 대상이 뒤바뀐다
- 평점 3종(`Integer`)·`paymentKey`/`pgOrderId`(`String`) 동종 연속
### `OrderCreateRequest`의 필드 선언 순서는 `OrderCreateCommand`와 다르다 (봉인)

**대상**: `backend/web-api/src/main/java/com/tastyhouse/webapi/order/adapter/in/web/request/OrderCreateRequest.java`
→ `toCommand(Long)`

이 record는 `deliveryAddressId`가 `usePoint`보다 먼저 선언돼 있어 `OrderCreateCommand`와 순서가 **일치하지 않는다.** 위치 기반 전달로 옮기면 두 값이 조용히 뒤바뀐다. 순서를 "맞추는" 리팩터링도 wire 계약(요청 JSON 필드 순서와 Swagger 스키마)에 영향을 주므로 하지 않고, 이름 기반 접근자 조립을 유지한다.
### shop·review 공개 경로 컨트롤러의 `@CurrentUser`는 `null`일 수 있다 — 비-null 가정으로 바꾸지 않는다

**대상**:
- `backend/web-api/src/main/java/com/tastyhouse/webapi/shop/adapter/in/web/ShopApiController.java` → `memberIdOrNull(MemberUserDetails)`, `getBestShops(...)`, `getLatestShops(...)`
- `backend/web-api/src/main/java/com/tastyhouse/webapi/shop/adapter/in/web/ShopBookmarkApiController.java` → `isBookmarked(...)`, `toggleBookmark(...)`
- `backend/web-api/src/main/java/com/tastyhouse/webapi/shop/adapter/in/web/ShopOrderInfoApiController.java` → `getShopDeliveryTip(...)`
- `backend/web-api/src/main/java/com/tastyhouse/webapi/review/adapter/in/web/ReviewApiController.java` → `memberIdOrNull(MemberUserDetails)`
- `backend/web-api/src/main/java/com/tastyhouse/webapi/review/adapter/in/web/ReviewLikeApiController.java` → `isLiked(...)`
- `backend/web-api/src/main/java/com/tastyhouse/webapi/review/adapter/in/web/ReviewCommentApiController.java` → `memberIdOrNull(MemberUserDetails)`, `getComments(...)`

컨트롤러 분할(`backend/docs/conventions/api-layer.md`의 "컨트롤러 분할 기준" 절)로 null 분기가 여러 컨트롤러에 흩어졌다. `memberIdOrNull` 헬퍼는 공유 유틸 없이 쓰는 컨트롤러마다 복제돼 있다.

shop·review의 공개 조회(GET)는 `PublicPaths.GET_PATTERNS`에 있어 비로그인 접근이 가능하고, 그때 principal이 `null`로 들어온다. 리뷰 쓰기(작성·수정·삭제·좋아요·댓글)·`/api/reviews/v1/{id}/blind`·`/api/reviews/v1/write/order-items/{id}`와 `POST /api/shops/v1/{id}/bookmark`는 인증이 필요해 익명이면 컨트롤러에 닿기 전에 401이 된다. `@CurrentUser`를 필수로 취급하거나 NPE 방어를 걷어내면 비로그인 손님 경로가 500으로 깨진다. 비로그인 시 배달지역 필터를 걸지 않고, 배달팁은 확정 계산 대신 **범위 모드**로 떨어뜨리며, 사장님만보기 리뷰는 본인 판정을 하지 않는다.
### `ProductBatchRequest.orderMethod` — 화면이 배달가/픽업가를 고르게 하지 않는다

**대상**: `backend/web-api/src/main/java/com/tastyhouse/webapi/product/adapter/in/web/request/ProductBatchRequest.java`
→ `orderMethod`

어느 채널 가격을 쓸지는 **서버가 주문유형으로 단독 결정한다**(`ProductPrice#resolvePrice`). 배치 조회도 상세 조회와 같은 파라미터를 받아 이미 해석된 단일 가격만 내려준다. **화면이 배달가/픽업가를 고르게 만들면 주문 접수의 `validateAmounts()`와 어긋나 전 주문이 거절된다.**
### `ProductPriceResponse` — 채널별 가격 세 벌·매장가를 내려주지 않는다

**대상**: `backend/web-api/src/main/java/com/tastyhouse/webapi/product/adapter/in/web/response/ProductPriceResponse.java`
→ 타입 전체

**채널별 가격 세 벌을 내려주지 않는다** — 화면이 배달가·픽업가 중에서 고르게 하면 클라이언트가 픽업가를 주장해 배달을 싸게 사는 우회가 생기고, 주문 금액 검증과 표시 가격이 갈린다. **매장가(`storePrice`)도 이 응답에 없다** — 결제에 쓰이지 않는 표시 전용 값이고 그 쓰임은 가게 단위 뱃지(`GET /api/shops/v1/{id}/price-badges`)뿐이다. 메뉴마다 매장가를 함께 내리면 계약에 없는 오프라인 가격표가 손님 앱으로 새어 나간다.
### `ShopPriceBadgeResponse` — 판정 근거를 담지 않는다 (플래그만)

**대상**: `backend/web-api/src/main/java/com/tastyhouse/webapi/shop/adapter/in/web/response/ShopPriceBadgeResponse.java`
→ 타입 전체

**플래그 2개만 내려주고 판정 근거(매장가·픽업가·커버리지 비율)는 담지 않는다.** 근거를 함께 내리면 손님 앱이 자체 판정을 시도할 수 있고, 매장가는 결제에 쓰이지 않는 표시 전용 값이라 손님 계약에 노출할 것이 아니다.

### 컨트롤러·설정에 `public`을 붙이지 않는다 (package-private 적용)

**대상**: `backend/web-api/src/test/java/com/tastyhouse/webapi/architecture/LayerRulesTest.java` → `controllersAndConfigsShouldNotBePublic`

`@RestController` 44개, `exception/GlobalExceptionHandler`(`@RestControllerAdvice`), `config` 패키지의 `SecurityConfig`·`PublicPaths`, `OpenApiConfig` 등 `config` 패키지 클래스를 package-private으로 좁혔다. 가드는 `@RestController`·`@RestControllerAdvice`와 `config` 패키지(단 `*SeedProperties` 제외)의 `public`을 금지한다. 이 클래스들은 부트스트랩 스캔으로만 등록되고 다른 패키지가 이름으로 부르지 않는다. **핸들러 메서드의 `public`은 유지한다** — `RateLimitAspect`·`@PreAuthorize`가 프록시로 감싸는 대상이다.

**public으로 남는 것**: `request/`·`response/`의 Request/Response record(컨트롤러와 다른 하위 패키지 — 옮기지 않기로 결정), `*Application`, `*SeedProperties`(부트스트랩 `@EnableConfigurationProperties`가 참조). 근거와 전체 범주는 `backend/docs/conventions/code-style.md`의 "접근 제어자 규칙 (내부 구현은 package-private)" 절.

---

## 코드 주석에서 이관된 설계 근거

<!-- 분류 B. 모듈 경계·앱 간 대조. 컨트롤러/Request/Response 작성 관례는 src/main/java/com/tastyhouse/webapi/AGENTS.md -->

### 손님 응답과 점주(ceo) 응답은 같은 경로여도 계약이 다르다 — 공용화하지 않는다 → **web-api/AGENTS.md** (앱 간 대조라 모듈 루트)

**대상**:
- `shop/adapter/in/web/ShopMenuCollectionImageApiController.java` → 타입
- `shop/adapter/in/web/response/ShopMenuCollectionImageResponse.java` → 타입
- `shop/adapter/in/web/ShopOrderNoticeApiController.java` → 타입
- `shop/adapter/in/web/response/ShopOrderNoticeResponse.java` → 타입
- `shop/adapter/in/web/ShopOriginInfoApiController.java` → 타입
- `shop/adapter/in/web/response/ShopOriginInfoResponse.java` → 타입
- `shop/adapter/in/web/response/ShopNoticeResponse.java` → 타입

ceo-api에 **URL 경로가 같은** 점주용 조회가 따로 있다. 두 앱은 서로 다른 호스트·포트로 서비스되므로 충돌하지 않으며, **응답 계약이 의도적으로 다르므로 각 모듈이 자기 버전을 소유하는 것이 맞다**("실제 쓰는 필드만" 원칙). 공용 record로 합치지 않는다.

| 응답 | 손님(web)에 없는 필드 | 이유 |
|---|---|---|
| 메뉴모음컷 | `status`, `rejectReason` | 손님에게는 승인된 것만 내려가 상태 필드가 무의미하고, 반려 사유는 점주 내부 정보 |
| 주문안내 | `hidden`, `hiddenReason`, 식별자 | 게시중단된 문구는 응답이 아예 만들어지지 않고 `data: null`. 관리자 조치 사유를 손님에게 노출하지 않는다. 가게당 1건이라 손님이 개별 조작할 대상이 아니다 |
| 원산지 | `updatedAt`, 미설정 시 빈 폼 기본값 | 손님에게 최종 수정 시각은 의미가 없고, 미설정이면 `data: null`로 화면이 영역을 통째로 감춘다(점주는 반대로 빈 폼 기본값을 받는다) |
| 가게 공지 | `exposed`, `hidden`, `updatedAt` | 사용자 화면이 쓰지 않는 내부 상태이므로 과잉 노출을 피한다 |

### 게시중단 리뷰 접근은 403이 아니라 404 — ceo 경로와 갈린다
**대상**: `review/adapter/in/web/ReviewBlindConsentApiController.java` → 타입

대상이 이미 게시중단된 비공개 리뷰이므로, 타인 리뷰 접근을 403이 아니라 **404(`REVIEW_NOT_FOUND`)로 응답해 존재 자체를 숨긴다.** ceo 경로와 응답 코드가 갈리는 것이 정상이다. 판단 근거는 도메인 서비스에 있다.
