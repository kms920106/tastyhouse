<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-06-02 | Updated: 2026-07-31 -->

# admin-api

## Purpose
관리자용 REST API 애플리케이션 (실행 가능한 Spring Boot bootJar). **application 계층은 `application-core`·`admin-application` 모듈에 있고, 이 모듈은 인바운드 어댑터(컨트롤러 + `request/`·`response/`)와 config·security 정책·부트스트랩만 담당한다.** 컨트롤러는 `com.tastyhouse.application.<ctx>.port.in`의 UseCase 인터페이스만 주입한다.

`admin`(관리자 계정)·`auth`(로그인/JWT)·`banner`·`bug`(버그 제보)·`ceo`(점주 계정)·`coupon`·`event`·`faq`·`file`·`member`(회원 관리)·`notice`·`order`·`partnership`·`point`·`policy`·`product`·`rank`·`review`·`shop` 도메인 관리 API를 제공한다.

**관리자 측 application 계층은 이 모듈이 아니라 `admin-application`(관리자 전용)과 `application-core`(공유)가 소유한다.** 유스케이스가 관리자 전용이라는 사실은 모듈 소속이 표현한다. web-api와 application 서비스를 공유하지 않는다(공유되는 것은 `domain`의 도메인 모델·write 포트·도메인 서비스와 `application-core`가 소유하는 다중 앱 공유 `{Ctx}QueryPort` 계약이며, 이쪽 변경은 소비 모듈 전체를 함께 확인해야 한다). ([결정 0036](../AGENTS.md#decision-0036))

> **`application`의 자바 패키지는 `com.tastyhouse.application` 하나를 코어와 앱 모듈이 나눠 쓴다.** 패키지만으로는 이 모듈이 주입하는 UseCase가 admin 것인지 알 수 없으므로 앱 소속은 Gradle 모듈이 표현한다 — admin 전용 UseCase·Command·서비스는 `admin-application` 모듈에 있다. 상세는 `application-core/AGENTS.md`·`admin-application/AGENTS.md` 참고.

**유스케이스당 서비스 1개 (서비스는 `admin-application` 소유)**: 규칙 정본은 [backend/docs/conventions/ports-cqrs.md](../docs/conventions/ports-cqrs.md#application-서비스-cqrs-분리-규칙-도메인commandservice도메인queryservice), 진행 순서는 `docs/tasks/usecase-service-split/README.md`, 경위는 [결정 0043](../application-core/AGENTS.md#decision-0043)다. admin에는 `{도메인}CommandService`/`{도메인}QueryService`가 하나도 없다. 연산 하나 = 포트(`<ctx>/port/in/`) 하나 = 서비스(`<ctx>/service/`) 하나다 — 명령 서비스 `{도메인}{동작}Service`(포트 `{도메인}{동작}UseCase`, `@Transactional`, domain write 포트·도메인 서비스만 주입, 생성/수정/삭제/상태전이)와 조회 서비스 `{도메인}{관점}QueryService`(포트 `{도메인}{관점}QueryUseCase`, `@Transactional(readOnly = true)`, `com.tastyhouse.application..port.out`의 `{Ctx}QueryPort` 인터페이스만 주입, 조회 전담 — Response 조립을 하지 않고 `*Result`를 반환한다). **컨트롤러는 서비스 구현이 아니라 연산마다 그 UseCase 인터페이스(`..port.in..`)를 주입한다** — 구체 서비스 클래스는 이 모듈의 컴파일 클래스패스에 보이지 않는다(`webAdaptersShouldNotDependOnApplicationServices`). 명령 서비스는 조회 포트(`*QueryPort`·`*QueryUseCase`)를, 조회 서비스는 write 포트를 서로 주입하지 않고, command 결과 응답은 커밋 이후 컨트롤러가 조회 포트로 재조회해 조립한다. 컨트롤러는 `com.tastyhouse.domain.*`를 import하지 않는다. **QueryDSL도 infrastructure도 절대 쓰지 않는다** — `src/main`에 `com.querydsl.*` import·`@QueryProjection` 선언·`com.tastyhouse.infrastructure..` import가 **전면 0건**이며 `architecture/LayerRulesTest`(ArchUnit)가 이를 차단한다. reference 구현: `admin-application`의 `notice/service/NoticeCreateService`·`NoticeUpdateService`·`NoticeDeleteService`·`NoticeManagementListQueryService`·`NoticeManagementDetailQueryService`.

## Key Files
| File | Description |
|------|-------------|
| `build.gradle` | web + springdoc 의존. **`application`**·`security-module`·`api-common-module`을 `implementation`으로 참조하고, `infrastructure:persistence`·`infrastructure:file-storage`·`infrastructure:redis`·`logging-module`은 **`runtimeOnly`**다(앱 `ModuleScanConfig`가 패키지 문자열로 스캔하므로 앱이 그 모듈의 클래스를 컴파일 타임에 볼 필요가 없다). 외부 연동은 **파일 저장 스타터 `infrastructure:file-storage` 하나뿐**이며(스타터가 싣는 벤더는 `firebase` 하나다), 결제는 PG 채널 스타터 `infrastructure:pg`(`runtimeOnly`)로 받는다 — 관리자 주문 취소가 PG 환불을 하기 때문이다. OAuth·메일/SMS 어댑터는 web-api 전용이라 이 모듈에 오지 않는다. QueryDSL 의존은 없다 |
| `src/main/resources/` | 관리자 앱 환경 설정 |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `src/main/java/com/tastyhouse/adminapi/` | 관리자 인바운드 어댑터 루트 — `config/`(JWT·Security), 각 도메인 폴더는 **`<ctx>/adapter/in/web/`(컨트롤러) + `request/` + `response/`**. **`response/`는 이 모듈이 소유한다** — 서비스·`port/in/`은 `application`이 소유한다. **공용 플럼빙(`ApiResponse`·`PageRequest`·`PaginationResponse`·`FileService`·`GlobalExceptionHandler`)은 이 모듈이 아니라 `api-common-module`(`com.tastyhouse.apicommon`) 소유**이며, `AdminApiApplication`이 그 패키지를 스캔한다 |
| `src/test/` | 관리자 API 테스트 |

## For AI Agents

### Working In This Directory
- **presentation(인바운드 어댑터) 레이어만 담당한다**: 컨트롤러는 도메인을 직접 호출하지 않고 `application`의 UseCase 포트를 통해서만 호출한다. JPA Repository·`EntityManager`를 직접 주입하지 않는다.
  - **이 모듈에 `@Service` 빈을 두지 않는다**: application 계층은 `application`이 소유하며, `architecture/LayerRulesTest#apiModuleMustNotContainApplicationLayer`가 이를 강제한다. `@RestController`는 `..adapter.in.web..`에만 둔다(짝 규칙 `restControllersShouldResideInWebAdapterPackage`).
  - **컨텍스트 패키지는 3층 구조다**: `<ctx>/adapter/in/web/`(컨트롤러) + `.../request/`(Request record) + `.../response/`(Response record). **`response/`는 이 모듈이 소유한다** — 유스케이스 계층에 Swagger·HTTP 표현을 두지 않기 위함이다. `service/`·`port/in/`은 이 모듈에 없다(`admin-application` 소유). web-api·ceo-api도 같은 3층이다.
  - 아래 CQRS 서술은 **`application` 모듈의 규칙**이며, 컨트롤러가 어느 포트를 주입할지 판단할 때 참고한다.
- 새 관리 기능 추가 시 도메인-폴더 + `request/`·`response/` 컨벤션을 따르고(둘 다 이 모듈), 서비스·포트는 `application`의 같은 컨텍스트 아래에 만든다. **Response는 `from(XxxResult)`로 읽기 계약을 통째로 받아 조립한다**(루트 `backend/docs/conventions/code-style.md`의 DTO 조립 규칙 — 챕터 06으로 개정됨).
- **import 순서 — 자사 그룹**: 이 모듈의 자사 import는 `application`(2순위) → `apicommon`·`security`(4순위) → `com.tastyhouse.adminapi.*`(5순위) 순서이며, `domain`·`infrastructure`는 레이어 규칙상 나올 수 없다. 5순위 안에서는 공용 인프라(이 모듈에 실재하는 것은 `common`·`config`)를 도메인 전용(`<도메인>.adapter.in.web`·`request`·`response`)보다 **위**에 둔다. 각 서브그룹 내부는 알파벳순, 사이 빈 줄 없음. 상세·근거·예시는 [backend/docs/conventions/code-style.md](../docs/conventions/code-style.md#코딩-스타일-import-순서) 참고.
- application의 서비스는 유스케이스당 1개이고, **컨트롤러는 그 UseCase 인터페이스(`..port.in..`)만 주입한다**(구체 서비스 클래스는 주입하지 않는다 — `webAdaptersShouldNotDependOnApplicationServices`). **이 모듈은 도메인 모델을 알지 않는다** — 컨트롤러뿐 아니라 `config..`·`security..` 등 어디서도 애그리거트·VO·리포지토리·도메인 서비스를 참조하지 않는다(`apiModuleShouldBeDomainModelFree`). carve-out은 없다 — 에러는 `ErrorResponses`/`ApiErrorCode`, 페이징은 `com.tastyhouse.application.shared.port.out.page`, enum은 `*Result`의 `String`으로 받는다. 승격(String → 도메인 enum)은 application 서비스가 담당한다. ([결정 0025](../AGENTS.md#decision-0025))
- **도메인 호출은 `application`의 서비스가 전담하고, 매핑은 양방향 모두 이 모듈의 책임이다** — Request → Command(컨트롤러의 `request.toCommand(...)`)와 Result → Response(Response record의 `from(XxxResult)`) 둘 다 인바운드 어댑터가 한다. ceo-api·web-api도 같다 — **3개 앱 전부 양방향 매핑이 인바운드 어댑터의 책임이다.**
- **부트스트랩에 `scanBasePackages`가 없다**: `AdminApiApplication`은 `@SpringBootApplication` + `@EnableConfigurationProperties(AdminSeedProperties.class)`와 static 중첩 `ApplicationLayerScanConfig`(필터 없는 `com.tastyhouse.application` 스캔)만 갖는다 — `scanBasePackages`/`@ComponentScan basePackages` 나열도 `excludeFilters`도 없다. 라이브러리 모듈은 두 번째 static 중첩 클래스 `ModuleScanConfig`(`@ComponentScan(basePackages = {"com.tastyhouse.infrastructure", "com.tastyhouse.security", "com.tastyhouse.logging", "com.tastyhouse.apicommon.ratelimit", "com.tastyhouse.apicommon.exception", "com.tastyhouse.apicommon.identifier"})`, 문자열이라 `runtimeOnly` 유지)가 스캔하고, 이 앱에 실리지 않는 모듈은 애초에 클래스패스에 없어(예: `infrastructure:oauth`는 web 전용) 제외 필터가 필요 없기 때문이다. 공용 `GlobalExceptionHandler`는 `apicommon.exception` 스캔으로 뜬다(빈 이름 `globalExceptionHandler`). `application`은 부트스트랩 중첩 `ApplicationLayerScanConfig`가 배선한다 — 직접 `@ComponentScan`을 달면 Spring 6.1에서 앱 기본 스캔이 사라지므로 중첩 클래스여야 한다. `domain`은 `@Component`/`@Service`/`@Configuration`이 0건이라(도메인 서비스는 POJO, 빈 등록은 infra `<ctx>/config/<Ctx>DomainConfig`) 스캔 대상이 아니다. 조립의 상한은 루트 [CLAUDE.md 컴포지션 루트 규칙](../docs/conventions/modules.md#컴포지션-루트-규칙-조립은-실행-앱-모듈의-것--챕터-03) 참고. ([결정 0038](../AGENTS.md#decision-0038))
- **도메인 enum도 컨트롤러/Request에 domain 타입으로 노출하지 않는다** — HTTP 경계는 `String`(다중값 `List<String>`)으로 받고, 서비스에서 domain enum의 `Enum.from(String)` 정적 팩토리로 승격한다(ID를 `Long`으로 받아 `XxxId.of()`로 승격하는 것과 대칭). String 파라미터에는 `@Schema(allowableValues={...})`/`@Parameter(...)`로 Swagger 후보값을 명시하고, 변환 실패는 domain enum `from()` 내부에서 `DomainException(DomainErrorCode.XXX_TYPE_UNKNOWN)`으로 처리한다(reference: `banner/service/BannerCreateService`·`BannerUpdateService`(유스케이스 분리 전 `BannerCommandService`), `BannerType.from`). 상세는 루트 CLAUDE.md 참고.
- **불변식은 `domain`에 둔다** — 한 트랜잭션에서 2개 이상 애그리거트 타입을 load & save하는 오케스트레이션과 무상태 정책·검증기는 아래로 내리고(포트를 주입받으면 `application/<ctx>/service/`, 포트가 없는 순수 로직이면 domain `<ctx>/model/` — domain에는 `service` 패키지가 없다), `application`의 CommandService는 트랜잭션 경계·VO 승격·명시적 `save` 호출·응답 조립만 담당한다. admin 전용 로직이라도 불변식이면 domain에 두어, web/ceo가 같은 유스케이스를 실행할 때 우회되지 않게 한다.
- **명시적 save 필수** (`application` 규칙): 도메인 모델은 순수 POJO라 JPA 더티 체킹으로 자동 flush되지 않는다. CommandService에서 도메인을 변경한 뒤 반드시 `repository.save(domain)`을 호출한다(누락 시 변경이 조용히 유실된다).
- **`PageResult` → `PaginationResponse<T>` 변환은 컨트롤러가 한다**: application이 `PageResult<XxxResult>`를 반환하고 컨트롤러가 `PaginationResponse.from(pageResult.map(XxxResponse::from))`으로 감싼다. 그래서 이 모듈은 페이징 계약 `com.tastyhouse.application.shared.port.out.page.PageResult`를 참조한다. QueryService가 `PaginationResponse<T>`를 조립하면 유스케이스 계층이 HTTP 표현에 의존하므로 application은 `PageResult`까지만 만든다. 도메인별 `XxxPageResponse` 래퍼는 만들지 않는다 — 상세는 루트 CLAUDE.md의 "페이징 응답 공용 제네릭 래퍼 규칙" 참고.
- **DTO 조립 시 `new` 직접 호출 지양**: Service에서도 command/condition/response를 `new`로 조립하지 않는다. 이 Service는 Request 타입이 아니라 개별 원시 파라미터(예: `String title, String content, boolean visible`)를 받고, 내부에서 대상 record의 정적 팩토리 `of(...)`/`from(...)`로 위임한다(reference: `NoticeManagementListQueryService#getNotices` → `NoticeSearchCondition.of(...)`. 유스케이스 분리 전 이름은 `NoticeManagementQueryService`(그 전에는 `NoticeQueryService`)이고, 같은 자리에 함께 들던 `NoticeCommandService#createNotice`는 지금 Command를 받는 `NoticeCreateService#createNotice`다. **`PaginationResponse.from(...)`은 컨트롤러가 조립한다**). **Request record가 `toCommand(...)`를 소유**하고 컨트롤러가 그 결과를 지역 변수로 추출해 UseCase에 넘긴다(완전 매핑 — 매핑은 인바운드 어댑터의 책임). 상세는 루트 CLAUDE.md 참고.
- **command/DTO와 식별자(`XxxId.of(id)`)는 지역 변수로 추출 후 넘긴다(command 서비스 호출 인자 인라인 조립 지양)**: `Xxx.of(...)` 팩토리 결과를 core command 서비스 호출 인자에 인라인으로 바로 넘기지 않고, 먼저 `Xxx command = Xxx.of(...);`로 추출한 뒤 전달한다. **command 서비스에 넘기는 식별자 승격 `XxxId.of(id)`도 지역 변수로 추출한다** — command와 함께 넘길 때(`XxxId xxxId = XxxId.of(id); service.method(xxxId, command);`)든 식별자만 단독으로 넘길 때(`delete`·상태전이)든 인자 자리에 인라인하지 않는다(이전 "짧은 식별자 승격은 인자 자리 허용" 예외 폐지). 조립과 호출을 문장 단위로 분리해 가독성·디버깅·도메인 간 형태 일관성을 높이기 위함이다. 예외(인라인 유지): 이미 지역 변수인 `SearchCondition`, **query(조회) 서비스 호출**에 넘기는 `XxxId.of(id)`, **`Command.of(XxxId.of(id), ...)`처럼 command 팩토리 내부에 중첩된 `Id.of`**(이때는 command만 추출), 응답 변환 `XxxResponse.from(...)`. 대체된 인라인 한 줄을 `//` 주석으로 남기지 않는다. CQRS 전환으로 core command 서비스 호출과 command DTO 자체는 사라졌지만, CommandService가 HTTP 경계의 `Long`을 domain VO로 승격하는 지점에서 이 관례가 유지된다(reference: `NoticeUpdateService#updateNotice`·`NoticeDeleteService#deleteNotice`(유스케이스 분리 전 `NoticeCommandService`), 동일 적용 `banner`·`coupon`·`policy`의 명령 서비스). 상세는 루트 CLAUDE.md 참고.
- **`record`는 별도 파일로 분리**: 도메인 application 서비스·컨트롤러 본문 안에 응답·결과 record를 중첩 선언하지 않고 도메인 폴더의 `response/`에 `public record`로 둔다(reference: `notice/response/NoticeListItemResponse`). 단, 표준 4필드 페이징 응답은 도메인 폴더에 만들지 않고 `common/PaginationResponse<T>`를 재사용한다. 상세는 루트 CLAUDE.md 참고.
- **GET 조회 파라미터는 개수와 무관하게(1개여도) `@ModelAttribute` Request record로 받는다**: 개별 `@RequestParam`을 나열하지 않고 `{도메인}SearchRequest`(`request/`, `public record`)로 묶어 `@Valid @ModelAttribute`로 받고, 페이징 `PageRequest`는 별도 인자로 병기한다. SearchRequest는 `toCondition()` 없는 순수 홀더로 두고 컨트롤러가 원시 필드로 언패킹해 Service에 넘기며, 이 Service는 개별 원시 파라미터를 받아 `{도메인}SearchCondition.of(...)`로 조립한다(`{도메인}Service` 시그니처 무변경). enum=`String`/`List<String>`, FK=`Long`, Swagger는 필드 `@Schema(allowableValues={...})`, 기본값은 compact constructor에서 정규화. 조회 파라미터가 없는(페이징만) GET·`@PathVariable`만 받는 단건 조회는 대상 아님. 기존 `@RequestParam` GET(`notice/getNotices` 등)은 수정 시 전환한다(reference: `NoticeSearchRequest`, 정착 선례 `common/PageRequest`). 상세는 루트 CLAUDE.md 참고.
- **`@PathVariable` 주 리소스는 `id`로 통일한다**: 컨트롤러가 `@RequestMapping`으로 이미 그 도메인에 스코프되므로 주 리소스 식별자는 단건 CRUD·중첩 하위 경로 모두 bare `id`로 쓰고(예: `/coupons/v1/{id}`, `/coupons/v1/{id}/issues`) 한 컨트롤러 안에서 `id`/`{도메인}Id` 혼재를 금지한다. 다른 애그리거트를 함께 참조하는 경우만 그 식별자를 `{도메인}Id`로 구분한다. 타입은 `Long` 유지(`@PathVariable Long id`) 후 Service에서 `XxxId.of(...)`로 승격한다(reference: `coupon/CouponApiController`). 상세는 루트 CLAUDE.md 참고.
- **중첩 경로의 부모 `@PathVariable`이 완전히 미사용이면 경로를 평탄화한다**: 하위 리소스 식별자가 전역 유니크 PK라 부모 없이 단독 식별이 가능하고, 핸들러·`{도메인}Service`·core 어디서도 부모 `id`를 쓰지 않는다면(소속 검증 로직 없음) `/v1/{id}/{하위리소스}/{하위id}` 경로에서 부모 세그먼트를 제거해 `/v1/{하위리소스}/{하위id}`로 바꾸고 미사용 `@PathVariable`을 제거한다(reference: `event/EventWinnerAdminApiController#deleteWinner`). 부모 id를 소속 검증에 실제로 쓰는 다른 핸들러는 대상이 아니다. 상세는 루트 CLAUDE.md 참고.
- **Request/Response record는 `@Schema`로 완전히 문서화한다**: 타입 레벨에 `@Schema(description = ...)`, 모든 필드에 `@Schema(description = ..., example = ...)`를 붙인다(컬렉션·중첩 record 필드는 example 생략 가능하나 description은 필수). Request는 Bean Validation 어노테이션 다음 줄에 `@Schema`를 두고 필수 필드는 `requiredMode = Schema.RequiredMode.REQUIRED`로 표시하며, enum 후보 `String`/`List<String>` 필드는 기존 `allowableValues = {...}`에 `description`을 병기한다(reference: `notice/request/NoticeUpdateRequest`, `banner/response/BannerListItemResponse`). 상세는 루트 CLAUDE.md 참고.
- **Rate Limit은 전면 적용하지 않고 `auth` 로그인 엔드포인트에만 최소 적용한다 (결정 근거)**: admin-api는 인증된 소수 관리자만 접근하는 내부 관리용 API이므로 일반 사용자 트래픽을 겨냥한 전면적 rate limit(검색·조회 API 등)은 불필요하다고 판단했다 — web-api처럼 불특정 다수가 호출하는 공개/준공개 엔드포인트가 없고, 트래픽 규모도 본질적으로 다르다. 다만 `auth/AuthApiController#login`만은 예외로 둔다: 로그인은 인증 이전 단계라 "인증된 관리자만 접근"이라는 전제가 적용되지 않고, 무차별 대입(brute-force)으로 관리자 계정을 탈취당하면 서비스 전체에 영향을 미치는 고위험 엔드포인트이기 때문이다. `AuthApiController#login`에만 `@RateLimit(limit = 10, windowSeconds = 60, keyType = RateLimitKeyType.IP, keyPrefix = "rate_limit:admin_login")`을 적용한다(web-api `login`과 동일한 제한값). 이 모듈에는 `ratelimit/`·`exception/` 패키지가 없다 — `@RateLimit`·`RateLimitAspect`·`RateLimitException`과 429 변환(공용 `GlobalExceptionHandler`)은 `api-common-module`, Redis 카운터는 `infrastructure:redis`가 담당한다. aspect 빈은 `ApiCommonRateLimitConfig`가 등록하고, 부트스트랩 `ModuleScanConfig`의 `"com.tastyhouse.apicommon.ratelimit"` 항목이 그 설정을 스캔하며 이 모듈은 `@Import`하지 않는다. **`keyPrefix`(`rate_limit:admin_login`)는 Redis 카운터 키이므로 개명하지 않는다.** 다른 도메인(banner/coupon/notice 등)의 CRUD 엔드포인트는 이 결정에 따라 rate limit 대상이 아니다.

### Testing Requirements
- `@SpringBootTest` 기반 컨트롤러 검증.
- **레이어 경계는 `src/test/.../architecture/LayerRulesTest`(ArchUnit)가 강제**한다 — 이 모듈 클래스가 대상인 규칙만 여기 있다: `controllersShouldNotDependOnPersistencePorts`(규칙 이름 유지 — `port.out.write` 패키지의 `LoadPort`·`SavePort` 금지), `controllersShouldNotDependOnQueryPorts`, `shouldNotDependOnQuerydsl`, `shouldNotDependOnInfrastructurePersistence`(`com.tastyhouse.infrastructure.jpa..` 금지), `controllersShouldBeDomainFree`, `requestRecordsShouldBeDomainAndInfraFree`, `webAdaptersShouldNotDependOnApplicationServices`(`..adapter.in.web..` → `..application.service..` 금지), `apiModuleMustNotContainApplicationLayer`, `restControllersShouldResideInWebAdapterPackage`, `apiModuleShouldBeDomainModelFree`, `useCaseFieldsShouldBeNamedUseCase`, `controllersAndConfigsShouldNotBePublic`, `appModuleShouldNotEnableAsync`, `seedersShouldDependOnUseCasesOnly`(아래 봉인 항목). 서비스·`port.in`이 대상인 규칙은 대상 클래스가 있는 `application-core`에 있다 — 서블릿·spring-web 플럼빙 금지는 `LayerRulesTest#applicationMustBeServletFree`(`MultipartFile`은 업로드 경계 타입이라 제외), CQRS 교차 주입 금지는 `LayerRulesTest#commandServicesShouldNotDependOnQueryPorts`, `port.in` 경계는 `#portInShouldNotDependOnWebPlumbing`·`#commandRecordsShouldBeBoundaryTyped`다(`applicationServicesShouldNotDependOnWebLayer`는 batch 잡 서비스만 보는 `BatchSchedulerRulesTest`에 있다). `allowEmptyShould(true)`를 쓰지 않으므로 대상 클래스가 0건이면 **공허 통과가 아니라 실패**로 드러난다.

### Common Patterns
- 컨트롤러 → `admin-application`의 유스케이스 서비스(명령 `{도메인}{동작}Service`/조회 `{도메인}{관점}QueryService` — 유스케이스 분리 전에는 `{도메인}CommandService`/`{도메인}QueryService` 쌍) → domain write 포트·도메인 서비스 또는 `com.tastyhouse.application..port.out`의 `{Ctx}QueryPort`. 컨트롤러는 HTTP 매핑만, 서비스는 트랜잭션 경계·승격·위임·변환을 담당한다(과거 `{도메인}Service` → core application 서비스의 2-hop 구조는 전환으로 제거되어 1-hop이다).
- application 서비스는 더 이상 web-api와 공유되지 않는다. 대신 `domain`의 write 포트·도메인 서비스 시그니처나 `{Ctx}QueryPort`의 메서드를 바꿀 때는 web-api·ceo-api·batch-module의 소비 지점을 함께 확인한다.
- **JWT 인증 메커니즘은 `security-module`의 `com.tastyhouse.security.jwt`에 공유**된다. `admin-application`의 `AdminJwtTokenProvider`(`@Component`)가 그 공용 provider를 상속해 `adminId` 클레임·`AdminUserDetails` 재구성만 주입한다(검증 토큰 없음). **공용 필터 빈은 `security-module`의 `SecurityModuleConfig`가 등록**하므로 이 앱에 조립 코드가 없다. 정책은 admin-api에 잔류: `config/security/SecurityConfig`·`PublicPaths`. `config/jwt/` 디렉터리는 없다.
- **인가 체인은 `.anyRequest().hasAnyRole("ADMIN", "SUPER_ADMIN")`**로 관리자 역할을 강제한다(심층 방어). `@PreAuthorize`는 더 세분화된 제어(예: `AdminApiController`의 `SUPER_ADMIN`)에만 추가로 쓴다.
- **`jwt.secret`은 web-api와 반드시 달라야 한다**(admin=`JWT_SECRET_ADMIN`). 동일 시크릿이면 회원 토큰이 admin 인증을 통과하는 권한 상승이 발생한다 — 상세는 `security-module/AGENTS.md`. 시크릿 교체 시 기존 admin 세션은 전면 무효화되므로 배포 시 관리자 재로그인 안내가 필요하다.
- **등록(POST) API는 생성된 `Long` id만 반환**한다: `ResponseEntity<ApiResponse<Long>>`로 PK 하나만 반환하고, 생성 응답 전용 래퍼 record를 만들거나 생성 직후 QueryService로 재조회해 상세 DTO를 반환하지 않는다. 행을 생성하고도 `ApiResponse<Void>`를 반환하지 않는다. 파일 업로드·인증/토큰 발급·토글/상태전이·POST-as-query·배치집계(`RankApiController#aggregate`, point `earn`/`deduct`)는 리소스 등록이 아니므로 적용 제외. reference: shop 하위 컨트롤러(`ShopApiController` 외 `Shop{X}AdminApiController` 9개 — 등록 POST 전부 `Long`)·`NoticeApiController#createNotice`. 상세는 루트 CLAUDE.md 참고.


## 설정 파일 (`src/main/resources/application.yml`)

서버 포트 `8090`, CORS 허용 오리진(`CORS_ALLOWED_ORIGINS`, 기본 `http://localhost:3010`), JWT 만료(access 1시간 / refresh 7일 / 로그인 상태 유지 30일), multipart 상한 10MB, 클라이언트 IP 판정 설정(`server.forward-headers-strategy: native` + `server.tomcat.remoteip.trusted-proxies: ${TRUSTED_PROXIES:}` — Tomcat `RemoteIpValve`가 `X-Forwarded-For`를 오른쪽부터 읽어 신뢰 프록시를 건너뛴다, [결정 0082](../api-common-module/AGENTS.md#decision-0082))를 담고, 공유 모듈의 설정을 `spring.config.import`로 끌어온다.

- **Redis 연결 설정은 이 파일이 갖지 않는다** — `infrastructure:redis` 모듈이 소유하고, 이 파일은 `classpath:application-redis.yml`을 import할 뿐이다. Redis 접속 정보를 바꿔야 하면 이 파일이 아니라 `infrastructure/redis/src/main/resources/application-redis.yml`을 본다.
- **`.env`를 `optional:file:.env[.properties]`와 `optional:file:backend/.env[.properties]` 두 경로로 선언한다.** `spring.config.import`의 `file:` 상대경로는 **JVM 작업 디렉터리(CWD) 기준으로 해석**되므로, 한 경로만 선언하면 실행 위치에 따라 `.env`가 조용히 로드되지 않는다. 두 줄을 함께 두어 **모노레포 루트에서 실행하는 경우와 `backend`에서 실행하는 경우를 모두 지원**한다. `optional:` 접두어라 없는 쪽은 건너뛴다. 그 밖의 디렉터리에서 `java -jar`를 실행하면 두 경로 모두 빗나가 DB 접속 정보 같은 필수 환경변수가 비므로, 실행 디렉터리 규칙은 루트 `CLAUDE.md`의 "실행 디렉터리(CWD) 주의"를 따른다.
- `jwt.secret`은 ``JWT_SECRET_ADMIN``를 읽는다(앱별로 반드시 달라야 하는 이유는 위 참고).
- **최초 SUPER_ADMIN 시드(`admin.seed.*`)** — 이 서비스에는 관리자 공개 가입이 없으므로 **첫 관리자는 부팅 시 주입**한다. `admin.seed.password`가 기본 센티넬 `__UNSET__`이면 **신규 시드를 거부**하므로, 운영·최초 기동 시 `ADMIN_SEED_PASSWORD` 환경변수가 필수다(비밀번호 없는 관리자 계정이 조용히 생기는 것을 막는 fail-fast). `ADMIN_SEED_USERNAME`(기본 `admin`)·`ADMIN_SEED_NAME`(기본 `최고관리자`)은 선택이다.

## 앱 수준 통합 테스트

`@SpringBootTest` + MockMvc로 이 앱 컨텍스트 전체(보안 필터·트랜잭션·커밋 후 리스너 포함)를 Testcontainers MySQL·Redis 위에 띄워 **HTTP → 서비스 → 실제 DB**를 검증합니다. `@Tag("integration")`이라 `./gradlew build`에는 포함되지 않습니다([결정 0085](../AGENTS.md#decision-0085)).

테스트를 추가할지·무엇부터 덮을지는 [가드·통합 테스트 추가 판단 기준 (사용자 피해 질문)](../AGENTS.md#가드통합-테스트-추가-판단-기준-사용자-피해-질문)을 따릅니다.

- **거절(403·400·409) 테스트는 허용 대조 케이스와 짝으로 둡니다.** 예: 타인은 403, 소유자는 200. 테스트가 토큰 오류·시드 누락 같은 엉뚱한 이유로 거절돼도 통과하는 거짓 통과를 막기 위해서입니다. 대조 케이스를 같은 시드의 다른 테스트가 맡고 있으면 그 테스트 ID를 밝힙니다.

보통은 리포 루트의 `python3 backend/scripts/integration_guard.py run`이 변경 경로로 대상을 판정해 실행하고 스탬프를 남깁니다([결정 0091](../AGENTS.md#decision-0091)). 아래는 한 태스크만 직접 돌릴 때의 명령입니다.

```bash
cd backend
DOCKER_HOST=unix://$HOME/.docker/run/docker.sock \
TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock \
./gradlew :admin-api:integrationTest
```

| 파일 (`backend/admin-api/src/test/java/com/tastyhouse/adminapi/integration/`) | 역할 |
|---|---|
| `support/IntegrationTestSupport` | 모든 통합 테스트의 부모(abstract). 컨테이너·컨텍스트·대체 빈·공통 `@BeforeEach`(`resetIntegrationState`) |
| `support/IntegrationFixtures` | 정리(`DELETE`)·시드용 `JdbcTemplate` 헬퍼. 빈이 아니라 기반 클래스가 테스트마다 만들어 `fixtures`로 제공. 현장결제 취소 시드는 `insertCompletedOnSitePayment(orderId, pgOrderId, amount)`(`CASH_ON_SITE`·`COMPLETED`·PG 없음)·`insertOnSiteEarnSettlement(paymentId, memberId, earnedPoint)`(`ON_SITE_EARN`·`COMPLETED`)·`setEarnedPoint(orderId, earnedPoint)`(취소 정산의 `earned_point` 스냅샷은 주문의 `earned_point`에서 옵니다) |
| `support/LockWaits` | `awaitLockWait(root, timeout)`: `INNODB_TRX`에 `trx_state = 'LOCK WAIT'`가 생길 때까지 200ms 간격으로 폴링하고 상한을 넘기면 실패. web-api `support/LockWaits`를 복제했다(앱마다 지원 코드를 복제해 두는 관례). **간격을 0.1초 이하로 줄이지 않는다** — `INNODB_TRX`는 마지막 읽기 뒤 0.1초가 지나야 내부 버퍼를 갱신해 실제 대기를 놓친다. 같이 쓰는 JDBC 접속 헬퍼 `openAppUserConnection()`(컨테이너 앱 계정)·`openRootConnection()`(root — `INNODB_TRX` 같은 `PROCESS` 권한 뷰용)은 `IntegrationTestSupport`에 있다 |
| `support/AccessTokenIssuer` | 이 앱의 `AdminJwtTokenProvider` 빈으로 실제 서명된 access token 발급. `admin(adminId)`(`ROLE_ADMIN`)·`superAdmin(adminId)`(`ROLE_SUPER_ADMIN`, DB 역할이 `SUPER_ADMIN`인 시드 계정용)·`issue(adminId, role)`, `refresh(adminId)`(같은 키로 서명한 refresh 토큰), `signedWithForeignKey(principalId, role)`(admin 키가 아닌 테스트 전용 키로 서명한 access 토큰 — web·ceo 토큰과 위조 관리자 토큰의 대역), `bearer(token)` |
| `ContextBootIntegrationTest` | 스모크 S1~S3: 컨텍스트 기동, `GET /api/orders/v1?page=0&size=10`(토큰 없으면 401, 관리자 토큰이면 200) |
| `order/OrderCancelIntegrationTest` | 관리자 주문 취소 `PATCH /api/orders/v1/{id}/status`(`CANCELLED`) X5~X10: PG 결제 완료 주문 취소(PG 환불 1회·쿠폰 복원·포인트 환급·정산 행 `COMPLETED`), 미결제 주문 취소는 PG 호출·정산 행 없이 복원, PG 거절 시 502 `ORDER_PAYMENT_CANCEL_FAILED`이고 DB 불변, PG 취소 요청이 예외로 끝나도 조회로 취소가 확인되면 X5와 같은 사후 상태로 200(X8 — 관리자 취소도 회원 취소와 같은 `PaymentCancellationProcessor#cancel`을 지난다는 것을 앱 수준에서 고정. `lookupCancellation`을 스텁하지 않으면 `@MockBean`이 null을 돌려줘 500이 된다). X9·X10은 현장결제 완료 주문(쿠폰 1장, 포인트 사용 없음, 적립 500P·`ON_SITE_EARN` 완료) 취소의 적립 회수입니다: X9 잔액 200P → 200·회수 이력 −200·잔액 0·쿠폰 복원·`CANCELLATION` 정산 `COMPLETED`(`PointLedgerService#reclaimEarnedPoints`의 `Math.min`이 회귀하면 잔액 부족 예외로 AFTER_COMMIT 정산 트랜잭션이 통째로 롤백돼 쿠폰 복원이 빠지는 것을 잡습니다) / X10 잔액 1,000P → 500 전액 회수·잔액 500(허용 대조). 포인트 사용 없이 시드하는 이유는 사용 포인트 환급이 회수보다 먼저 일어나 잔액을 늘리기 때문입니다. 회원 × 관리자 교차 경합은 [`cross-app-integration-test`](../cross-app-integration-test/AGENTS.md) C1~C6이 두 앱 jar를 함께 띄워 검증한다 |
| `order/OrderConfirmIntegrationTest` | 관리자 주문 확인 `PATCH /api/orders/v1/{id}/status`(`CONFIRMED`) K1~K4: 접수 주문에 PG 결제 대기(K1)·결제 행 없음(K2)·현장결제 대기(K3)이면 409 `ORDER_CONFIRM_PAYMENT_NOT_COMPLETED`이고 주문·결제 불변(K3은 점주 현장결제 완료가 여전히 가능한 상태), 결제 완료(K4, 정상 흐름에서는 생기지 않는 조합을 jdbc로 시드)면 200·주문 `CONFIRMED`(허용 대조 — K1~K3의 409가 결제 상태 때문임을 보인다). 결제 → 주문 잠금 순서와 판정 순서는 [결정 0106](../../docs/domain/order.md#decision-0106) |
| `order/OrderDeleteIntegrationTest` | 관리자 주문 삭제 `DELETE /api/orders/v1/{id}` D1~D6: 결제 완료 `CONFIRMED` 주문(D1)·결제 없는 `PENDING`(D2)·`PREPARING`·`COMPLETED`(D3, `@ParameterizedTest`) 삭제는 409 `ORDER_NOT_DELETABLE`이고 `is_deleted=0`·상태 불변(D1은 결제 `COMPLETED` 유지·PG `cancelPayment` 0회), `CANCELLED` 삭제는 200·`is_deleted=1`(D4, 허용 대조 — D1~D3의 409가 토큰·시드 문제가 아니라 상태 때문임을 보인다), 같은 주문 재삭제도 200(D5, 멱등), 없는 id는 404 `ORDER_NOT_FOUND`(D6). 판정은 `Order#delete`가 소유한다([결정 0111](../../docs/domain/order.md#decision-0111)). 토큰은 `tokens.superAdmin(seedAccountId())` |
| `member/MemberWithdrawalIntegrationTest` | 관리자 강제 탈퇴 `POST /api/members/v1/{id}/withdrawal` A1~A2: 결제 완료 `CONFIRMED` 주문이 있는 회원은 409 `WITHDRAWAL_ORDER_IN_PROGRESS`·회원 `ACTIVE`·`MEMBER_WITHDRAWAL` 0행(A1), `CANCELLED` 주문만 있으면 200·`DELETED`·탈퇴 이력 1행(A2, 허용 대조). web 탈퇴와 같은 `OrderInProgressCheckService`를 거친다([결정 0112](../../docs/domain/member.md#decision-0112)). 토큰은 `tokens.superAdmin(seedAccountId())` |
| `member/MemberStatusWithdrawalRaceIntegrationTest` | 회원 정지 `PATCH /api/members/v1/{id}/suspend`·정지 해제 `PATCH /api/members/v1/{id}/activate` × 탈퇴 경합 S1~S4. 탈퇴 대역(별도 JDBC 연결)이 회원 행을 `FOR UPDATE`로 잠그고 `DELETED`로 바꾼 채(미커밋) 요청을 보내 `LockWaits`로 잠금 대기를 관측한 뒤 대역을 커밋·롤백한다: 정지 × 탈퇴 커밋(S1)·정지 해제 × 탈퇴 커밋(S2, 시드 `SUSPENDED`)은 400 `MEMBER_STATUS_CHANGE_NOT_ALLOWED`·`DELETED` 유지, 대조로 탈퇴 롤백이면 정지 200·`SUSPENDED`(S3)·정지 해제 200·`ACTIVE`(S4). 잠금 조회 전 코드에서도 저장 UPDATE가 기다려 잠금 대기는 관측되므로, 수정 전후를 가르는 단언은 응답 코드와 최종 `member_status`다([결정 0116](../../docs/domain/member.md#decision-0116)). 토큰은 `tokens.superAdmin(seedAccountId())` |
| `coupon/CouponIssueIntegrationTest` | 관리자 쿠폰 회원 발급 `POST /api/coupons/v1/{id}/issues` I1~I3: 발급 200·`data`가 회원 쿠폰 id·미사용 `MEMBER_COUPON` 1행(I1), 같은 회원·원장 순차 재발급은 409 `COUPON_ALREADY_ISSUED`이고 1행 그대로(I2, 허용 대조 I1), 동시 발급 두 건은 200 1건·409 `COUPON_ALREADY_ISSUED` 1건·500 없음·1행(I3, `@RepeatedTest(5)`). I3은 두 요청이 모두 존재 확인을 통과해야 INSERT 유니크 충돌 경로를 밟으므로 비결정적입니다 — 어느 경로든 기대 결과는 같아 항상 통과하지만, 충돌 번역 회귀를 결정적으로 잡는 것은 단위 테스트 `MemberCouponPersistenceAdapterTest#translatesUniqueViolationOnInsert`·`CouponIssueServiceTest#issueCoupon_translatesUniqueConflictToAlreadyIssued`입니다([결정 0110](../../docs/domain/coupon.md#decision-0110)). 토큰은 `tokens.superAdmin(seedAccountId())` |
| `point/PointAdjustIntegrationTest` | 관리자 포인트 수동 적립·차감 `POST /api/points/v1/members/{memberId}/earn`·`/deduct` J1~J9: 적립 200·잔액 증가·`EARNED` 이력(J1), 없는 회원 번호 적립은 404 `MEMBER_NOT_FOUND`이고 그 번호의 `POINT`·`POINT_HISTORY` 행 0(J2, 허용 대조 J1, [결정 0109](../../docs/domain/point.md#decision-0109)), 포인트 행 없는 실제 회원의 첫 적립은 행 자동 생성(J3), 차감 200·`USE` 음수 이력(J4), 잔액 초과 400 `POINT_INSUFFICIENT`(J5, 대조 J4), 행 없음 404 `POINT_NOT_FOUND`(J6), 금액 0·빈 사유 400 `INVALID_INPUT`(J8), admin 키 + `ROLE_USER` 403 `ACCESS_DENIED`(J9, 대조 J1). J7은 잔액 1,000에 600 차감 두 건을 `CountDownLatch`로 동시에 보내 200 1건·400 1건·잔액 400을 확인합니다. `POINT` 행 비관적 락([결정 0058](../../docs/domain/point.md#decision-0058))이 두 요청을 직렬화하므로 정상 코드의 결과는 결정적입니다. 다만 두 요청이 우연히 겹치지 않으면 락이 없어도 같은 결과가 나오므로, 락 회귀를 이 테스트가 잡는 것은 확률적입니다. 결정적 방어선은 `infrastructure:jpa`의 `PointConcurrencyIntegrationTest`입니다. 시드 계정은 DB 역할이 `SUPER_ADMIN`이라 `tokens.superAdmin(seedAccountId())`로 발급합니다 — `tokens.admin(...)`이면 토큰 역할이 DB와 달라 401입니다(G14) |
| `authz/AdminApiAuthzIntegrationTest` | 관리자 API 인가 G1~G15(회원 상세 `GET /api/members/v1/{id}`·주문 취소 `PATCH /api/orders/v1/{id}/status`·관리자 생성 `POST /api/admins/v1`): 토큰 없음 401 `AUTH_REQUIRED`, 다른 키로 서명한 `ROLE_USER`·`ROLE_CEO`·위조 `ROLE_ADMIN` 토큰과 refresh 토큰은 401(`errorCode` 없음)이고 위조 관리자의 주문 취소는 PG 취소 0회·DB 불변, admin 키 + `ROLE_USER`·`ROLE_CEO`는 403 `ACCESS_DENIED`, `ROLE_ADMIN`의 관리자 생성은 403 `ACCESS_DENIED`·`ADMIN` 행 불변. 허용 대조는 G8(`ROLE_ADMIN` 회원 상세 200·주문 취소 200, PG 취소 1회)과 G10(`ROLE_SUPER_ADMIN` 관리자 생성 201, 새 행 `role` `ADMIN`). G8·G9는 시드 계정(DB `SUPER_ADMIN`)이 아니라 테스트가 만든 `ADMIN` 행으로 토큰을 발급한다. 역할 재확인(G11~G15): 토큰 발급 뒤 DB에서 강등(G11)·비활성(G12)·삭제(G13)·승격(G14)되면 401 `AUTH_REQUIRED`이고 강등·비활성은 관리자 생성·주문 취소가 DB를 바꾸지 않는다. G15는 실제 로그인 → 강등 → refresh로 받은 새 토큰이 회원 상세 200·관리자 생성 403 `ACCESS_DENIED`(refresh 권한이 DB 현재 역할에서 나온다). 시드 계정의 role·status는 어떤 테스트에서도 바꾸지 않는다(컨텍스트를 공유하는 다른 테스트가 오염된다) |
| `product/StorePriceApprovalRaceIntegrationTest` | 매장가 인증 승인 × 점주 가격·할인가 변경 경합 V1~V4. 점주 대역(별도 JDBC 연결)이 가격 행의 배달가를 바꾼 채(미커밋) 승인을 요청하고 `LockWaits`로 잠금 대기를 관측한다: 대역 커밋이면 200·새 배달가와 승인된 매장가가 모두 남고(V1), 롤백이면 200·원래 배달가와 승인된 매장가가 남는다(V2, 대조). 수정 전후를 가르는 단언은 V1의 최종 배달가다([결정 0117](../AGENTS.md#decision-0117)). V3·V4는 대역이 상품 행에 할인가 8,000원을 쓴 채(미커밋) 픽업가를 7,000원으로 만드는 승인을 요청한다: 커밋이면 400 `PRODUCT_DISCOUNT_PRICE_EXCEEDS_SELLING_PRICE`·가격과 가게 인증과 신청 불변(V3), 롤백이면 200·픽업가 7,000원(V4, 대조)([결정 0128](../../docs/domain/product.md#decision-0128)) |
| `product/ProductBasePriceSyncIntegrationTest` | 관리자 메뉴 등록·수정의 정가와 기본 가격 행 일치 B1~B8. 등록하면 가격 행 1개(B1), 정가 수정은 기본 행만 바꿈(B2), 정가·할인가 동시 인하 200(B3), 할인가 > 정가 400·변화 없음(B4). B5는 매장가 승인 대역(별도 JDBC 연결)이 가게를 잠근 채 정가를 매장가보다 올리는 요청을 보내 가게 잠금 대기를 관측하고, 대역 커밋 뒤 200·매장가 NULL·인증 해제를 단언한다([결정 0121](../../docs/domain/product.md#decision-0121)). B6·B7은 메뉴그룹이 없는 메뉴(`product_category_id` NULL)의 등록·수정이 성공하고 메뉴그룹이 빈 채로 정가와 가격 행이 맞는지 본다. 메뉴그룹은 관리자 요청에서 필수가 아니다. B8은 둘째 가격 행(7,000원)보다 큰 할인가가 400 `PRODUCT_DISCOUNT_PRICE_EXCEEDS_SELLING_PRICE`이고 정가·할인가·모든 가격 행이 롤백되는지 본다([결정 0128](../../docs/domain/product.md#decision-0128)) |
| `product/ProductOptionGroupMaxSelectIntegrationTest` | 관리자 옵션그룹 등록 `POST /api/products/v1/{id}/option-groups`의 최대 선택 개수 하한 D1~D2: `maxSelect` 0은 400 `INVALID_INPUT`·그 메뉴의 묶음 0건(D1), 1은 200·저장값 1(D2, 허용 대조). [결정 0130](../../docs/domain/product.md#decision-0130) |
| `shop/ApprovalRequestRaceIntegrationTest` | 심사요청 승인 경합 A1~A4. 대역(별도 JDBC 연결)이 요청 상태를 바꾼 채(미커밋) 승인을 요청하고 `LockWaits`로 잠금 대기를 관측한다: 점주 취소 커밋이면 가게 이미지 승인이 409 `SHOP_IMAGE_CHANGE_REQUEST_NOT_PENDING`·기존 이미지 유지(A1), 다른 관리자의 승인 커밋이면 메뉴 이미지 승인이 400 `PRODUCT_IMAGE_CHANGE_REQUEST_NOT_PENDING`·메뉴 이미지 1건(A3), 롤백이면 각각 200(A2·A4, 대조). 수정 전 코드에서는 A1·A3이 200으로 실패한다([결정 0117](../AGENTS.md#decision-0117)) |
| `shop/ShopPhoneNumberAdminSyncIntegrationTest` | 가게 생성 `POST /api/shops/v1`·수정 `PUT /api/shops/v1/{id}`의 대표번호 동기화 P1~P6: 생성하면 목록에 대표 1건·`SHOP.phone_number` 일치·관리자 이력 2건(P1), 새 번호로 수정하면 목록에 추가되어 유일한 대표가 되고 가게 저장에 덮이지 않음(P2), 등록된 번호로 수정하면 행 추가 없이 대표 교체(P3), 빈 값·현재 대표와 같은 번호면 번호와 이력 불변(P4), 11번째 새 번호는 400 `SHOP_PHONE_NUMBER_LIMIT_EXCEEDED`이고 가게 이름까지 롤백(P5, 허용 대조 P2), 번호가 하나도 없는 가게는 보낸 번호가 첫 번호이자 대표(P6). [결정 0123](../../docs/domain/shop.md#decision-0123) |
| `coupon/CouponUpdateDeleteRaceIntegrationTest` | 쿠폰 수정 `PUT /api/coupons/v1/{id}` × 삭제 경합 C1·C2. 삭제 대역(별도 JDBC 연결)이 쿠폰을 `FOR UPDATE`로 잠그고 `is_deleted = 1`로 바꾼 채(미커밋) 수정을 요청하고 `LockWaits`로 잠금 대기를 관측한다: 대역 커밋이면 404 `COUPON_NOT_FOUND`·삭제 유지·원래 이름(C1), 롤백이면 200·이름 변경·삭제 안 됨(C2, 대조). 수정 전 코드에서는 C1이 200으로 실패하고 지운 쿠폰이 되살아난다([결정 0117](../AGENTS.md#decision-0117)) |
| `bug/BugReportAssignResolveRaceIntegrationTest` | 담당자 지정 `PATCH /api/bug-reports/v1/{id}/assignee` × 처리 완료 경합 B1·B2. 처리 완료 대역(별도 JDBC 연결)이 신고를 `FOR UPDATE`로 잠그고 `RESOLVED`·답변·처리 시각을 기록한 채(미커밋) 담당자 지정을 요청하고 `LockWaits`로 잠금 대기를 관측한다: 대역 커밋이면 200·담당자 지정·`RESOLVED`와 답변 유지(B1), 롤백이면 200·담당자 지정·`IN_PROGRESS`·답변 없음(B2, 대조). 수정 전 코드에서는 B1의 완료 상태와 답변이 옛 값으로 덮여 실패한다([결정 0117](../AGENTS.md#decision-0117)) |
| `policy/PolicyActivateRaceIntegrationTest` | 약관 활성화 `PATCH /api/policies/v1/{id}/current` 경합 P1·P2. 처음 현재 약관은 C다. 다른 활성화 대역(별도 JDBC 연결)이 같은 종류의 약관을 id 순으로 모두 `FOR UPDATE`로 잠그고 C 해제·B 지정을 한 채(미커밋) A 활성화를 요청하고 `LockWaits`로 잠금 대기를 관측한다: 대역 커밋이면 200·현재 약관은 A 하나(P1), 롤백이면 200·C가 해제되어 A 하나(P2, 대조). C를 시드하지 않으면 수정 전 코드가 기다릴 행이 없어 대기 관측이 시간 초과로 실패한다. 수정 전 코드에서는 P1의 현재 약관이 A와 B 둘이 되어 실패한다([결정 0117](../AGENTS.md#decision-0117)) |
| `rank/RankPrizeReregisterIntegrationTest` | 랭킹 경품 등록 `POST /api/ranks/v1/periods/{id}/prizes`·수정 `PUT /api/ranks/v1/prizes/{prizeId}`의 등수 중복 R1~R5: 삭제한 등수에 다시 등록하면 200이고 두 번 되풀이해도 된다(R1), 살아 있는 등수로 등록(R2)·수정(R3)하면 409 `RANK_PRIZE_RANK_DUPLICATED`이고 데이터 불변, 자기 등수 유지와 빈 등수로의 이동은 200(R4, 허용 대조). R5는 별도 JDBC 연결이 같은 등수를 INSERT한 채(미커밋) 등록을 요청해 `LockWaits`로 잠금 대기를 관측하고, 커밋 뒤 409·살아 있는 경품 1건을 단언한다. 수정 전 코드에서는 R2·R3·R5가 500으로 실패한다([결정 0136](../../docs/domain/rank.md#decision-0136)) |

- **컨테이너는 싱글턴입니다.** `IntegrationTestSupport`의 static 블록에서 `start()`만 하고 `@Testcontainers`/`@Container`는 쓰지 않습니다. `@Container static`은 테스트 클래스가 끝날 때마다 컨테이너를 멈추는데, Spring이 캐시한 컨텍스트는 옛 포트를 쥐고 있어 다음 클래스에서 연결이 끊깁니다. `@ServiceConnection`은 `@Testcontainers` 없이도 상위 클래스의 static 컨테이너 필드를 찾습니다.
- **앱당 컨텍스트는 1개입니다.** `@MockBean`·프로퍼티는 `IntegrationTestSupport`에서만 선언합니다. 하위 테스트 클래스에 `@MockBean`·`@TestPropertySource`·`@DirtiesContext`를 붙이면 Spring이 컨텍스트를 하나 더 만들고, 같은 컨테이너에 `spring.sql.init`이 다시 돌아 `schema.sql`의 `CREATE TABLE`(`IF NOT EXISTS` 없음)이 "Table already exists"로 실패합니다. 대체 빈이 더 필요하면 기반 클래스를 고칩니다.
- **테스트 클래스·메서드에 `@Transactional`을 붙이지 않습니다.** 결제 승인·취소 실행기는 단계마다 트랜잭션을 끊고 그 사이에 PG를 호출하며, `PaymentEventListener`는 커밋 후(`AFTER_COMMIT`) `REQUIRES_NEW`로 동작합니다. 테스트가 한 트랜잭션으로 감싸면 커밋이 일어나지 않아 이 흐름이 재현되지 않습니다.
- **프로필은 `integration`입니다(`src/test/resources/application-integration.yml`).** `test` 프로필을 쓰지 않습니다 — 통합 테스트는 반드시 실제 `backend/schema.sql`(`spring.sql.init.schema-locations: file:${tastyhouse.schema}`, Gradle `integrationTest` 태스크가 넘기는 시스템 프로퍼티)과 `ddl-auto: validate`로 띄웁니다. 엔티티와 `schema.sql`이 어긋나면 기동이 실패합니다.
- **로컬 DB에 붙지 않는 보장은 `@ServiceConnection`입니다.** yml의 `DB_URL`·`DB_USERNAME`·`DB_PASSWORD`는 `application-mysql.yml` placeholder 해석용 더미이고, datasource·Redis 접속 정보는 컨테이너 값이 우선합니다. IDE에서 리포 루트를 작업 디렉터리로 실행해 `backend/.env`가 로드돼도 마찬가지입니다.
- yml의 나머지 더미 값: `JWT_SECRET_ADMIN`(Base64 256bit 이상)·`TOSS_SECRET_KEY`·`FIREBASE_STORAGE_BUCKET`·`admin.seed.password`(컨테이너 DB는 항상 비어 있어 `AdminSeeder`가 계정을 만들려 하고, 기본값 `__UNSET__`이면 `IllegalStateException`으로 기동이 실패합니다), `file.provider: none`.

**대체 빈**

| 빈 | 이유 |
|---|---|
| `@MockBean FileStoragePort` | `file.provider: none`이면 Firebase 구현(`FirebaseFileStorage`·`FirebaseStorageConfig`, 둘 다 `@ConditionalOnProperty(havingValue = "firebase")`)이 등록되지 않아 구현 빈이 0개가 되고, mock이 그 자리를 채웁니다. 서비스 계정 키 없이 기동하기 위한 것입니다. |
| `@MockBean PgPaymentGatewayPort` | 실제 구현은 `application-core`의 `PgPaymentGatewayRouter` 하나뿐이고 토스 API를 호출합니다. 테스트가 시나리오별로 결과를 지정합니다. |

- **PG mock 기본 스텁**: 매 테스트 전 `reset` 후 `supports(any())`를 `true`로 둡니다. Mockito 기본값 `false`로 두면 승인은 `PgPaymentConfirmService#confirmPgPayment`에서 `PG_PROVIDER_UNSUPPORTED`로 끝나고, 취소는 `PaymentCancellationProcessor#cancel`이 `pgCancelRequired() && supports(...)`로 판정하므로 **PG 취소를 조용히 건너뛰고 DB만 취소**합니다. 그러면 "환불 호출 없음"이 가짜 결함으로 보입니다.
- **정리 방식**: 공통 `@BeforeEach`가 `CLEANUP_TABLES` 목록(결제 `PAYMENT_BENEFIT_SETTLEMENT`·`PAYMENT_REFUND`·`PAYMENT`, `ORDERS`, 포인트 `POINT`·`POINT_HISTORY`, 쿠폰 `COUPON`·`MEMBER_COUPON`, `SHOP`, `MEMBER`)의 행을 전부 `DELETE`하고, `ADMIN`에서는 시드 계정(`admin.seed.username`) 외의 행을 `DELETE`합니다. 시드 계정은 기동 시 `AdminSeeder`가 한 번만 만들므로 지우면 다시 생기지 않습니다. 시드 계정 id는 `IntegrationFixtures#seedAccountId`로 얻습니다. `schema.sql`에 FK가 없어 삭제 순서는 상관없습니다. 시나리오가 새 테이블에 쓰면 그 테이블을 `IntegrationFixtures`의 정리 대상에 추가합니다.
- **미결제 주문 취소(X6)의 시드에는 `PAYMENT` 행을 넣지 않습니다.** `PaymentCancellationService#prepareByOrder`는 `FAILED`가 아닌 결제 행이 있으면 일반 취소 경로로 보내므로, 현장결제 `PENDING` 행을 넣으면 미결제 경로(`cancelUnpaid`)를 검증하지 못합니다. 두 경로는 포인트 환급 사유("결제 취소 환불" / "관리자 주문 취소 환불")와 정산 행 유무로 구분됩니다.
- **토큰**: `Authentication`의 principal을 `AdminUserDetails`(이 앱의 `JwtPrincipal` 구현)로 만들어야 principal id claim이 채워집니다.
- **인가 실패의 응답 정책**: 토큰이 없으면 401 `AUTH_REQUIRED`(`JwtAuthenticationEntryPoint`), 다른 키로 서명한 토큰·만료 토큰·refresh 토큰은 401이고 `errorCode`가 없습니다(`JwtAuthenticationFilter`가 거부한 ProblemDetail). admin 키로 서명했지만 관리자가 아닌 역할은 403 `ACCESS_DENIED`(`SecurityConfig`의 `hasAnyRole("ADMIN","SUPER_ADMIN")` → `JwtAccessDeniedHandler`), `ROLE_ADMIN`으로 SUPER_ADMIN 전용 API를 호출하면 403 `ACCESS_DENIED`(`@PreAuthorize` → `GlobalExceptionHandler#handleAccessDenied`)입니다. 역할은 DB가 아니라 토큰 claim에서 읽으므로 시드 계정 id 하나로 여러 역할 토큰을 만들 수 있습니다.
- **다른 앱 토큰은 `MemberJwtTokenProvider`·`CeoJwtTokenProvider`로 만들지 않습니다.** `web-application`·`ceo-application`은 이 모듈의 클래스패스에 없습니다(`ApplicationModuleClasspathTest`). `AccessTokenIssuer#signedWithForeignKey`가 security-core의 `JwtTokenProvider`를 다른 키로 직접 생성합니다. 서명 검증이 빠지면 위조 `ROLE_ADMIN` 토큰(G3)이 401이 아니라 200이 되어 실패합니다. 이 테스트는 "admin 키가 아닌 키는 거부"만 증명하며, 운영의 `JWT_SECRET_WEB`·`JWT_SECRET_CEO`가 `JWT_SECRET_ADMIN`과 실제로 다르다는 것은 배포 설정에서 따로 확인해야 합니다.

## Dependencies

### Internal
- `application` (implementation) — 코어(공유 도메인 서비스·`port.out` 계약·리스너).
- `admin-application` (implementation, 앱 마커 제거로 추가) — admin 전용 UseCase 인바운드 포트(컨트롤러가 주입)·Command·서비스. **다른 앱의 application 모듈을 추가하지 않는다** — 필터 없는 스캔이라 그 앱의 빈이 전부 뜬다(`ApplicationModuleClasspathTest`가 막는다)
- `infrastructure:persistence` (**`runtimeOnly`**): 소스 import는 0건이고, 부트스트랩의 컴파일 타임 참조도 없다. 부트스트랩 `ModuleScanConfig`의 `"com.tastyhouse.infrastructure"` 문자열 스캔이 등록하므로 `runtimeOnly`가 그대로 유지된다. 은닉은 의존 스코프가 아니라 ArchUnit(`LayerRulesTest`)이 담당하고, 컴파일 타임 은닉도 `runtimeOnly`가 실제로 보장한다
- `infrastructure:file-storage` — 파일 저장 스타터. `infrastructure:firebase`(`application`의 포트 `FileStoragePort`(`application.file.port.out`) 구현 — 파일 업로드)를 묶어 전이로 공급하므로 **앱은 벤더 모듈을 직접 선언하지 않는다**. 코어 `infrastructure:restclient`(`RestClient.Builder` customizer만 — 예외·에러코드는 갖지 않는다. 에러코드는 던지는 모듈이 소유)는 파일 저장 SPI가 삭제된 뒤 스타터의 조립 대상에서 빠져 **이 앱의 `runtimeClasspath`에 없다**(webflux는 리포 전체에서 제거됐다). **OAuth·메시징 모듈은 의존하지 않는다** — 관리자 화면에는 소셜 로그인·메일/SMS 발송 유스케이스가 없다
- `infrastructure:pg` (**runtimeOnly**) — 결제 PG 채널 스타터(벤더 `tosspayments`). 관리자가 주문 상태를 `CANCELLED`로 바꾸면 코어 `PaymentCancellationProcessor#cancelByAdmin`이 PG 환불까지 하므로 필요하다. 이 의존으로 `infrastructure:restclient`도 전이로 실린다. 설정은 `application.yml`의 `classpath:application-pg.yml` import이고, 운영 환경에 `TOSS_SECRET_KEY`가 있어야 관리자 취소의 PG 호출이 성공한다
- `logging-module`, `security-module`
- `infrastructure:redis` (**runtimeOnly**) — rate limit 카운터와 `StringRedisTemplate` 빈. 부트스트랩 `ModuleScanConfig`의 `com.tastyhouse.infrastructure` 스캔으로 등록되며 `@Import`하지 않는다(설정 클래스는 `RedisModuleConfig`)
- `api-common-module` — `ApiResponse`·`PaginationResponse`·`PageRequest`·`FileService`·공용 `GlobalExceptionHandler`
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

**예외 — `spring-boot-starter-data-redis`는 직접 선언하지 않는다.** 이 앱은 Redis 타입을 참조하지 않으므로 `runtimeOnly project(':infrastructure:redis')`가 유일한 Redis 선언이다. 근거: 접두사를 생성자로 주입하려고 `StringRedisTemplate`을 직접 참조하던 클래스가 없다.

**키 접두사 (불변 계약)**: `application.yml`의 `security.token-store.key-prefix: "admin:"` → `admin:rt:{username}`·`admin:bl:{accessToken}`. **콜론을 빠뜨리면**(`admin`) 키가 `adminrt:`가 되어 **예외 없이** 기존 세션이 전부 무효화된다.

**이것은 어댑터 모듈을 `implementation`으로 되돌리는 것과 다르다.** 앱이 보는 것은 `StringRedisTemplate`이라는 **라이브러리 타입**뿐이고, `infrastructure:redis`의 어댑터 클래스(`RedisRateLimitCounter` 등)는 여전히 컴파일 타임에 보이지 않는다 — 헥사고날 은닉은 그대로다. 두 판단을 섞어 "전이가 끊겼으니 모듈을 다시 `implementation`으로" 되돌리지 않는다.

<!-- MANUAL: -->

## 봉인·가드 목록

<!-- 분류 A. admin-api 고유분. 3앱 공통분은 backend/AGENTS.md "계층 규칙 봉인 — api 앱 3종 공통" 참조 -->

**대상**: `backend/admin-api/src/test/java/com/tastyhouse/adminapi/architecture/LayerRulesTest.java`

이 파일의 규칙 대부분은 web-api·다른 앱과 동일하며, 그 공통분은 [backend/AGENTS.md](../AGENTS.md)의 "계층 규칙 봉인 — api 앱 3종 공통"에 있다. **아래는 이 앱 고유의 차이다.**


### `ApplicationModuleClasspathTest` — 다른 앱의 application 모듈이 클래스패스에 섞이지 않게 막는다 (앱 마커 제거)

**대상**: `backend/admin-api/src/test/java/com/tastyhouse/adminapi/ApplicationModuleClasspathTest.java` → `loadsOnlyOwnApplicationModule`
· 단정 본문 `backend/application-core/src/testFixtures/java/com/tastyhouse/architecture/ApplicationLayerScanAssertions.java` → `assertLoadsOnlyOwnApplicationModule(ModuleOrigin.ADMIN)`
· 출처 판정 `backend/application-core/src/testFixtures/java/com/tastyhouse/architecture/ModuleOrigin.java` → `of(JavaClass)`

**무엇을 확인하나**: 이 앱의 테스트 클래스패스에서 `com.tastyhouse.application` 패키지 클래스(main 출력만)를 ArchUnit으로 읽고, 각 클래스의 출처 모듈(`ModuleOrigin.of`)을 모은 집합이 **정확히 `{application-core, admin-application}`**인지 본다. 클래스가 어느 모듈의 jar·클래스 디렉터리에서 왔는지로 판정하므로 모듈에 별도 표식 파일을 두지 않는다. `ModuleOrigin`은 Gradle 출력만 인정하므로 이 테스트는 Gradle로 실행한다(IntelliJ 자체 빌드 출력 `out/production`이면 예외로 실패).

**왜 막는가**: `ApplicationLayerScanConfig`는 **필터 없이** `com.tastyhouse.application`을 스캔한다. 무엇이 뜰지는 클래스패스가 정한다("클래스패스 존재 = 활성화"). 그래서 누가 이 모듈 `build.gradle`에 다른 앱의 application 모듈(예: `:web-application`)을 실수로 추가하면, 컴파일도 기동도 성공한 채 **그 앱의 빈·권한 경계가 이 앱에 통째로 실린다.** 이 테스트가 그것을 막는다. 집합에 `admin-application`이 없으면 자기 앱 모듈이 빠진 것이고, 다른 `*-application`이 있으면 다른 앱 모듈이 섞인 것이다.

| 항목 | 현재 |
|---|---|
| 다른 앱 빈이 뜨는 것을 막는 수단 | 클래스패스에 다른 앱 모듈이 없음 + 이 테스트 |
| application 계층 의존 | `implementation project(':application-core')` + `implementation project(':admin-application')` |

### `ApplicationLayerScanConfigTest` — 부트스트랩 스캔 설정의 오기입·직접 선언을 막는다

**대상**: `backend/admin-api/src/test/java/com/tastyhouse/adminapi/ApplicationLayerScanConfigTest.java`
→ `AdminApiApplication`의 static 중첩 클래스 `ApplicationLayerScanConfig`·`ModuleScanConfig`(`backend/admin-api/src/main/java/com/tastyhouse/adminapi/AdminApiApplication.java`)의 `@ComponentScan`
· 단정 본문 `backend/application-core/src/testFixtures/java/com/tastyhouse/architecture/ApplicationLayerScanAssertions.java`

**무엇을 확인하나**: 테스트 4건이 fixture의 단정 메서드를 하나씩 부른다. 앱 테스트에는 앱마다 다른 값(부트스트랩 클래스·스캔 패키지 목록)만 두고, **단정을 바꿀 때는 fixture 하나만 고친다** — 4개 앱이 같은 단정을 복사해 두면 한 앱만 고쳐져 가드가 갈라지므로 `testFixtures(project(':application-core'))`로 공유한다.

| 테스트 | 호출 | 단정 |
|---|---|---|
| `scansApplicationLayerWithoutFilters` | `assertScansApplicationLayerWithoutFilters(AdminApiApplication.class)` | 부트스트랩의 중첩 클래스 중 `@ComponentScan`/`@ComponentScans`를 가진 것이 정확히 `ApplicationLayerScanConfig`·`ModuleScanConfig` 2개 · `ApplicationLayerScanConfig`는 static `@Configuration`이고 `basePackages == {"com.tastyhouse.application"}`, `value`·`basePackageClasses` 비어 있음, `useDefaultFilters == true`, include·exclude 필터 없음 |
| `bootstrapShouldNotDeclareScanOrImportDirectly` | `assertBootstrapDoesNotDeclareScanOrImport(AdminApiApplication.class)` | 부트스트랩 자체에 직접 선언된 `@ComponentScan`·`@ComponentScans`·`@Import`가 없음 · `@SpringBootApplication`의 `scanBasePackages`·`scanBasePackageClasses`가 비어 있음 |
| `scansLibraryModulesByPackageName` | `assertScansModulesWithoutFilters(AdminApiApplication.class, …)` | `ModuleScanConfig`(static `@Configuration`)의 `basePackages`가 정확히 `infrastructure`·`security`·`logging`·`apicommon.ratelimit`·`apicommon.exception`·`apicommon.identifier`(전부 `com.tastyhouse.` 접두, 순서 포함)이고 필터 없음 · 각 패키지에서 컴포넌트가 1개 이상 발견됨 |
| `libraryModulesShouldNotSelfRegisterAsAutoConfiguration` | `assertNoTastyhouseAutoConfiguration()` | Boot `ImportCandidates`의 `AutoConfiguration.imports` 후보에 `com.tastyhouse.` 항목이 없음(imports 파일 재유입 차단) |

중첩 클래스는 단순명으로 찾으므로 이름을 바꾸거나 지우면 "must declare nested ApplicationLayerScanConfig"(또는 `ModuleScanConfig`)로 실패한다. 단정은 순수 자바 리플렉션 `getDeclaredAnnotation`으로 읽는다 — Spring `MergedAnnotations`는 `@SpringBootApplication` → `@EnableAutoConfiguration` → `@Import`를 따라가 "`@Import` 없음" 단정이 항상 실패하므로 쓰지 않는다. **스캔 목록을 바꾸면 이 테스트의 기대 목록도 함께 고친다.**

**왜 막는가**: application 계층 스캔에 필터가 생기거나 `basePackages`가 바뀌면 자기 앱 빈이 조용히 빠지거나 엉뚱한 패키지가 섞이고, `ModuleScanConfig`의 패키지 이름 하나가 틀리면 그 라이브러리 모듈의 빈이 예외 없이 사라진다. 어느 쪽도 컴파일은 통과한다. 다른 앱 모듈이 클래스패스에 섞이는 사고는 위 `ApplicationModuleClasspathTest`가 막는다.

**왜 중첩 클래스인가**: Spring Framework 6.1.5 `ConfigurationClassParser`는 직접 붙은 `@ComponentScan`을 먼저 모으고 하나라도 있으면 메타 애노테이션(`@SpringBootApplication` 안의 스캔)을 무시한다. `@SpringBootApplication` 클래스에 직접 달면 앱 자기 패키지 스캔과 Boot의 `TypeExcludeFilter`·`AutoConfigurationExcludeFilter`가 조용히 사라지므로 금지다(위 마지막 단정이 이를 막는다). 중첩 `@Configuration`은 별도 설정 클래스로 처리돼 안전하며, 부작용으로 application 클래스패스 스캔이 기동 시 2회 돌지만 빈 집합은 같다.

### `RequestIdPositiveConventionTest` — Request의 ID 필드는 `@Positive`를 단다

**대상**: `backend/admin-api/src/test/java/com/tastyhouse/adminapi/validation/RequestIdPositiveConventionTest.java`
→ `requestIdsUsePositive()`

`*Request` record의 `Long` 타입 `id`·`…Id` 필드와 `List<Long>` 타입 `…Ids` 필드의 원소에 `@Positive`가 있는지 검사한다. 대상이 50개보다 적게 잡히면 스캔이 깨진 것으로 보고 실패한다. 빠뜨리면 0 이하 ID가 400이 아니라 500이 된다. 규칙은 `backend/docs/conventions/api-layer.md`의 "ID 필드" 항목, 경위는 [결정 0142](../AGENTS.md#decision-0142).

### `seedersShouldDependOnUseCasesOnly` — 이 앱에만 있는 규칙

**대상**: `backend/admin-api/src/test/java/com/tastyhouse/adminapi/architecture/LayerRulesTest.java`
→ `seedersShouldDependOnUseCasesOnly()`

부트스트랩(`..config..`)도 UseCase 인터페이스만 주입한다. 구체 서비스 주입은 금지다.

`webAdaptersShouldNotDependOnApplicationServices`가 `..adapter.in.web..`로 대상을 좁히므로 **이 규칙이 없으면 `config..`의 구체 서비스 주입이 무검사 사각지대가 된다.** `AdminSeeder`는 구체 서비스가 아니라 인바운드 포트(`AdminUsernameExistsQueryUseCase` 등)를 주입한다.

**시더가 없는 web-api와 `config..`가 없는 batch-module에는 대상 0건이라 두지 않는다(공허 통과 회피).**

### `PersistencePrimaryRulesTest` — 여러 기술이 함께 구현하는 아웃바운드 포트는 `@Primary`가 정확히 1개 (banner-write-primary → notice-mybatis-legacy)

**대상**: `backend/admin-api/src/test/java/com/tastyhouse/adminapi/architecture/PersistencePrimaryRulesTest.java` → `eachSharedOutboundPortHasExactlyOnePrimaryImplementation`
· 검사 대상 `backend/infrastructure/jpa/src/main/java/com/tastyhouse/infrastructure/jpa/notice/persistence/NoticeJpaPersistenceAdapter.java`·`backend/infrastructure/jpa/src/main/java/com/tastyhouse/infrastructure/jpa/notice/query/NoticeJpaQueryAdapter.java`(`@Primary`) · `backend/infrastructure/mybatis/src/main/java/com/tastyhouse/infrastructure/mybatis/notice/persistence/NoticeMyBatisPersistenceAdapter.java`·`backend/infrastructure/mybatis/src/main/java/com/tastyhouse/infrastructure/mybatis/notice/query/NoticeMyBatisQueryAdapter.java`(`@Primary` 없음)

원문 취지: `com.tastyhouse.infrastructure`(테스트 제외)의 `@Repository` 클래스를 그 클래스가 구현하는 application `..port.out..` 인터페이스(쓰기 포트·조회 포트 모두)별로 모은다. 구현이 2개 이상인 포트는 `@Primary` 구현이 **정확히 1개**여야 한다 — 0개면 단일 주입에서 `NoUniqueBeanDefinitionException`, 2개면 primary 중복 예외가 나는데, 둘 다 **컨텍스트 기동은 성공하고 주입 시점에야** 드러나므로 빌드 단계에서 잡는다. 규칙 정본은 `backend/docs/conventions/ports-cqrs.md`의 "영속 포트 기술 중립 규칙".

| 항목 | before (banner-write-primary) | after (notice-mybatis-legacy) |
|---|---|---|
| 메서드명 | `eachSharedWritePortHasExactlyOnePrimaryImplementation` | `eachSharedOutboundPortHasExactlyOnePrimaryImplementation` |
| 수집 범위 | `..port.out.write..` 쓰기 포트만 | `..port.out..` 전체 — 조회 포트(`{Ctx}QueryPort`)도 같은 포트를 두 기술이 구현하게 됐기 때문 |
| 공존 포트(anchor 대상) | `BannerLoadPort`·`BannerSavePort` | `NoticeLoadPort`·`NoticeSavePort`·`NoticeQueryPort`·`NoticeManagementQueryPort` |
| 이 앱에 두는 이유 | "JPA·MyBatis가 함께 실리는 유일한 앱" | 아래 항목 — 이제 web-api에도 함께 실리지만 위치는 그대로 둔다 |

- **이 앱에 두는 이유**: ArchUnit은 **그 앱의 테스트 클래스패스**에 실린 클래스만 읽는다(`runtimeOnly`로 받은 jpa·mybatis 클래스도 읽힌다). web-api도 `infrastructure:mybatis`를 `runtimeOnly`로 의존하므로 jpa·mybatis가 함께 실리는 앱은 web·admin 둘이다. 두 앱의 클래스패스에 실린 영속 어댑터 집합이 같아 어느 쪽에 둬도 결과가 같으므로, 기존 위치(admin-api)를 유지하고 **web-api에 복제하지 않는다**(복제하면 같은 검사가 두 번 돌 뿐이다). ceo-api·batch-module에 두면 mybatis가 없어 공존 포트가 0건이 된다. ([결정 0053](../infrastructure/mybatis/AGENTS.md#decision-0053))
- **anchor**: 구현이 2개 이상인 포트가 1개 이상이어야 한다(현재 notice 4개). 공존 포트가 사라지면 공허 통과하지 않고 실패한다 — 그때는 이 테스트를 지우는 것이 맞는지(공존 구현 자체를 없앴는지) 먼저 확인한다.
- **한계**: `@Repository`가 붙은 구현만 수집한다. `@Component`·`@Bean` 메서드로 등록한 구현은 수집 대상 밖이라 이 가드가 보지 못한다 — 영속 어댑터는 `@Repository`로 등록한다는 관례에 기대고 있다(MyBatis 어댑터 2개도 `@Repository`다). `List<Port>` 주입(두 구현이 모두 들어간다)도 검사하지 않는다(현재 0건).
- **반증 확인**: JPA 어댑터의 `@Primary`를 지우거나 MyBatis 어댑터에도 붙이면 이 테스트가 실패한다.

### `shouldDependOnOauthSpiOnlyNotProviderPackages`는 이 모듈에 두지 않는다

web-api에 있는 이 규칙을 **이 모듈에 복제하지 않는다** — admin에는 소셜 로그인이 없어 대상 0건으로 **공허하게 통과**하기 때문이다(전환 전 이 앱의 `LayerRulesTest`에도 없던 규칙이다).

### 이하 — 챕터 06에서 코드 주석으로부터 이관된 가드

<!-- 분류 A. 원문 주석은 챕터 06에서 제거됐으므로 이 절이 그 금지 지시의 유일한 소재지다 -->

### `AdminSeeder.seedSuperAdmin` — 시더는 도메인 enum을 참조하지 않는다 (검출 시점이 늦춰지는 대가 포함)

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/config/AdminSeeder.java`
→ 클래스 `AdminSeeder`, `seedSuperAdmin(...)`

`role`은 도메인 enum이 아니라 **문자열**(`"SUPER_ADMIN"`)로 넘긴다. HTTP 경계가 도메인 enum을 `String`으로 받고 승격은 서비스가 `Enum.from(String)`으로 수행한다는 도메인 enum 경계 규칙(`backend/docs/conventions/domain-model.md`)을 **부트스트랩에도 동일하게** 적용한 것이며, `AdminCreateRequest`가 `allowableValues`로 같은 문자열을 쓰는 것과 대칭이다. 덕분에 이 모듈은 `com.tastyhouse.domain..`를 알지 않는다(`apiModuleShouldBeDomainModelFree`). **여기에 도메인 enum 참조를 되살리지 말 것.**

대가는 명확히 기록한다. 승격·검증은 `AdminCreateService#createAdmin`의 `AdminRole.from(command.role())`이 담당하므로 **상수명이 어긋나면 `DomainException(DomainErrorCode.ADMIN_ROLE_UNKNOWN)`(구 단일 `ErrorCode`는 삭제됨)으로 신규 시드 경로에서 부팅이 실패**한다. 다만 이 검증은 멱등성 체크(`existsByUsername`) **이후**에 있어 이미 시드된 DB에서는 시드가 생략되어 드러나지 않는다 — enum 참조를 뗀 대가로 잃은 것은 컴파일 게이트가 아니라 **검출 시점**이다(빈 DB 최초 기동까지 지연).

### `AdminSeeder.seedSuperAdmin` — 기본(취약) 비밀번호 시드 차단 가드

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/config/AdminSeeder.java`
→ `seedSuperAdmin(...)` 내 `seedProperties.isDefaultPassword()` 분기

기본(취약) 비밀번호로 운영에 시드되는 것을 방지한다 — **신규 시드 시에는 외부 주입 비밀번호를 강제**하며, 미주입이면 `IllegalStateException`으로 **부팅을 실패시킨다**. 이 fail-fast를 완화하거나 기본값 시드를 허용하도록 바꾸지 말 것. (위 role 가드와 부팅 실패라는 점은 같으나 예외 타입이 다르다 — 이쪽은 `IllegalStateException`, 저쪽은 `BusinessException`.)

### `AdminSeedProperties.UNSET_PASSWORD` — 센티넬 값 봉인

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/config/AdminSeedProperties.java`
→ `UNSET_PASSWORD`, `isDefaultPassword()`

`ADMIN_SEED_PASSWORD` 미설정 시의 센티넬 값(`__UNSET__`)이다. **이 값이면 시드를 거부(fail-fast)한다.** 센티넬을 실제 사용 가능한 기본 비밀번호로 바꾸면 위 가드가 무력화된다.

### `AdminRoleRevalidationFilter` — `@Component`를 달지 않고 `SecurityConfig`가 `addFilterBefore` 다음에 `addFilterAfter`로 등록한다

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/config/security/AdminRoleRevalidationFilter.java`
→ 클래스 `AdminRoleRevalidationFilter`, `backend/admin-api/src/main/java/com/tastyhouse/adminapi/config/security/SecurityConfig.java` → `securityFilterChain(HttpSecurity)`

- 공유 `JwtAuthenticationFilter`가 claim으로 만든 인증을 DB의 현재 역할·상태로 재확인한다. 판정: adminId 행이 없거나 ACTIVE가 아니면 인증을 지운다. claim의 관리자 역할(`ROLE_ADMIN`·`ROLE_SUPER_ADMIN`)이 `ROLE_{DB role}`과 다르면(강등·승격 모두) 인증을 지운다. 관리자 역할 claim이 없는 토큰은 그대로 둔다(기존처럼 403). 인증이 지워지면 진입점이 401 `AUTH_REQUIRED`를 내고, admin 프론트는 로그인 화면으로 보낸다.
- **`@Component`를 달지 않는다.** 달면 Spring Boot가 일반 서블릿 필터로 한 번 더 등록해 시큐리티 체인 밖에서도 실행된다.
- **`addFilterBefore(jwtAuthenticationFilter, …)`를 먼저, `addFilterAfter(…, JwtAuthenticationFilter.class)`를 그다음에 호출한다.** 순서를 뒤집으면 아직 등록되지 않은 필터를 기준으로 삼아 기동 시 `IllegalArgumentException`이 난다.
- DB 조회 예외를 잡지 않는다(fail-closed — 조회가 실패하면 요청이 거부되고 권한이 새지 않는다. 예외가 `ExceptionTranslationFilter` 앞에서 나 컨테이너의 `/error` 디스패치를 타므로 실제 상태코드는 500 또는 401일 수 있으며, MockMvc로는 재현되지 않는다).
- 공유 `security-module`의 필터는 web·ceo도 쓰므로 고치지 않는다. 결정 경위는 [결정 0093](#decision-0093).

### `SecurityConfig.securityFilterChain` — `anyRequest().hasAnyRole("ADMIN","SUPER_ADMIN")`는 심층 방어이므로 `authenticated()`로 완화하지 않는다

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/config/security/SecurityConfig.java`
→ `securityFilterChain(HttpSecurity)`

- 공개 경로는 `PublicPaths.PATTERNS`에서 **중앙 관리**한다(여기에 개별 경로를 흩어 놓지 말 것). Swagger 경로는 `PublicPaths.SWAGGER_PATTERNS`로 분리돼 `springdoc.api-docs.enabled`(`SPRINGDOC_ENABLED`)가 참일 때만 공개된다.
- 로그아웃(`/api/auth/v1/logout`)은 **인증만** 필요하다 — 특정 역할을 요구하지 않는 이유는 임의 토큰이 블랙리스트에 등록되는 것을 막기 위함이다.
- 나머지 API는 **관리자 역할 필수**다. 이것은 심층 방어로, 잘못 발급·유출된 비-관리자 토큰이 `authenticated()`만으로 통과하는 것을 차단한다. **`authenticated()`로 낮추지 말 것.**

### `ShopBusinessHourResponse` / `ShopBreakTimeResponse` / `ShopHygieneBadgeResponse` — 필드가 같아도 ceo·공유 모듈로 통합하지 않는다

**대상**:
`backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/response/ShopBusinessHourResponse.java` → 클래스 `ShopBusinessHourResponse`
`backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/response/ShopBreakTimeResponse.java` → 클래스 `ShopBreakTimeResponse`
`backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/response/ShopHygieneBadgeResponse.java` → 클래스 `ShopHygieneBadgeResponse`

과거에는 admin·ceo가 바이트 동일하다는 이유로 `api-common-module`이 `ShopBusinessHourResponse`를 단독 소유했으나, 그 위치는 **표현 계약을 공유 웹 어댑터 모듈이 갖는** 배치라 application 계층이 그것을 조립하려면 api-common에 의존해야 했다. **지금은 앱별로 각자 소유한다.** admin·ceo가 같은 필드 구성을 갖는 것은 중복이 아니라 **우연히 일치한 앱별 응답 계약**이며, 한쪽 화면 요구가 바뀌면 다른 쪽을 건드리지 않고 갈라질 수 있어야 한다. **"똑같으니 합치자"로 되돌리지 말 것.** `ShopBreakTimeResponse`·`ShopHygieneBadgeResponse`도 같은 이유로 이 모듈이 소유한다.

### `ShopRequestCommentResponse` — ceo-api 동명 record와 통합 금지

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/response/ShopRequestCommentResponse.java`
→ 클래스 `ShopRequestCommentResponse`

ceo-api의 동명 record와 필드가 같지만 **통합하지 않는다** — 각 모듈이 자기 응답 계약을 소유하는 이 저장소의 관례이고, 담당자 화면에서 작성자 표기가 갈릴 여지가 있다. 작성자 실명·식별자는 **양쪽 모두 노출하지 않는다.**

### `ShopOrderNoticeResponse` — 점주용 동명 record와 통합 금지

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/response/ShopOrderNoticeResponse.java`
→ 클래스 `ShopOrderNoticeResponse`

점주용(`ceoapi.shop.response.ShopOrderNoticeResponse`)과 필드 구성이 같지만 **소비자가 다른 응답이라 각 모듈이 자기 사본을 소유한다.** admin/web Result 충돌 시 통합 금지 원칙과 동일한 취지로, 화면 계약이 갈릴 여지를 남긴다.

### `StorePriceVerificationSearchRequest` — `ProductApprovalSearchRequest`와 합치지 않는다

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/product/adapter/in/web/request/StorePriceVerificationSearchRequest.java`
→ 클래스 `StorePriceVerificationSearchRequest`

`ProductApprovalSearchRequest`를 재사용하지 않는 이유는 **상태 집합이 다르기 때문**이다 — 인증 요청은 `IN_PROGRESS`(검수 착수)를 갖는다. 한 record를 공유하면 Swagger의 `allowableValues`가 어느 한쪽에 대해 **거짓말을 하게 된다.** 중복처럼 보여도 합치지 말 것.

### `ProductOptionCreateRequest.cupCount` — `@Min`/`@Max`를 붙이지 말 것

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/product/adapter/in/web/request/ProductOptionCreateRequest.java`
→ 컴포넌트 `cupCount`

범위(1~10) 검증은 Bean Validation이 아니라 **도메인 계층(`CupDepositPolicy#validateCupCount`)이 소유한다.** 여기에 `@Min`/`@Max`를 다시 붙이면 경계별로 다른 문구가 나가 `DomainErrorCode.PRODUCT_OPTION_CUP_COUNT_INVALID`의 통합 메시지("1개 이상 10개 이하")와 어긋난다.

### `ShopRiderPickupLocationUpdateRequest` — 좌표 범위 판정을 Request로 끌어올리지 않는다

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/request/ShopRiderPickupLocationUpdateRequest.java`
→ 클래스 `ShopRiderPickupLocationUpdateRequest`

좌표 범위 판정은 도메인(`ShopRiderGuide`)이 담당한다 — **점주 경로(ceo-api)와 같은 게이트가 적용되어야 하므로 Request로 끌어올리지 않는다.** Bean Validation으로 옮기면 admin 경로만 다른 게이트를 갖게 된다.

### `ShopAmenityCategoryUpdateRequest` / `ShopFoodTypeCategoryUpdateRequest` — 식별 키는 수정 요청에 포함하지 않는다

**대상**:
`backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/request/ShopAmenityCategoryUpdateRequest.java` → 클래스 `ShopAmenityCategoryUpdateRequest`
`backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/request/ShopFoodTypeCategoryUpdateRequest.java` → 클래스 `ShopFoodTypeCategoryUpdateRequest`

편의시설 유형(`amenity`)·음식 유형(`foodType`)은 카테고리를 식별하는 키라 **생성 이후 변경할 수 없다**(도메인 `ShopAmenityCategory.amenity`·`ShopFoodTypeCategory.foodType`이 `final`). 따라서 수정 요청 record에 **포함하지 않는다.** 지정은 등록 시에만 한다 — `ShopAmenityCategoryCreateRequest`·`ShopFoodTypeCategoryCreateRequest`.

### `ShopRiderVisitGuideDeleteRequest` — 사유를 쿼리 파라미터로 옮기지 않는다

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/request/ShopRiderVisitGuideDeleteRequest.java`
→ 클래스 `ShopRiderVisitGuideDeleteRequest`

부적합 라이더 안내 문구 삭제 조치 요청. 사유를 쿼리 파라미터가 아니라 **바디로 받는 이유는 한글 사유가 URL에 그대로 로깅되는 것을 피하기 위함**이다. `DELETE`인데 바디가 있다는 이유로 쿼리 파라미터로 되돌리지 말 것.

### 컨트롤러·설정에 `public`을 붙이지 않는다 (package-private 적용)

**대상**: `backend/admin-api/src/test/java/com/tastyhouse/adminapi/architecture/LayerRulesTest.java` → `controllersAndConfigsShouldNotBePublic`

`@RestController` 48개, `config` 패키지의 `SecurityConfig`·`PublicPaths`, `AdminSeeder`, `OpenApiConfig` 등 `config` 패키지 클래스를 package-private으로 좁혔다. 가드는 `@RestController`·`@RestControllerAdvice`와 `config` 패키지(단 `*SeedProperties` 제외)의 `public`을 금지한다. 이 클래스들은 부트스트랩 스캔으로만 등록되고 다른 패키지가 이름으로 부르지 않는다. **핸들러 메서드의 `public`은 유지한다** — `RateLimitAspect`·`@PreAuthorize`가 프록시로 감싸는 대상이다.

**public으로 남는 것**: `request/`·`response/`의 Request/Response record(컨트롤러와 다른 하위 패키지 — 옮기지 않기로 결정), `*Application`, `*SeedProperties`(부트스트랩 `@EnableConfigurationProperties`가 참조). 근거와 전체 범주는 `backend/docs/conventions/code-style.md`의 "접근 제어자 규칙 (내부 구현은 package-private)" 절.

## 코드 주석에서 이관된 설계 근거

<!-- 분류 B. 모듈 구조와 그 근거 (챕터 06 이관) -->

### `AdminSeeder` — 최초 SUPER_ADMIN 시드를 부트스트랩에 두는 이유

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/config/AdminSeeder.java`
→ 클래스 `AdminSeeder`, `seedSuperAdmin(AdminUsernameExistsQueryUseCase, AdminCreateUseCase, AdminSeedProperties)`

admin 앱에는 **공개 회원가입이 없으므로** 첫 관리자는 부팅 시 **멱등하게**(`existsByUsername` 선행 체크) 주입한다. 초기 자격증명은 `application.yml`의 `admin.seed.*`(`AdminSeedProperties`)에서 주입한다.

이 시더는 `admin-api`·`ceo-api`에만 있는 ArchUnit 규칙 **`seedersShouldDependOnUseCasesOnly`의 앵커**다(`web-api`에는 이 규칙이 없다). 규칙은 `..config..` 패키지가 `com.tastyhouse.application..service..`에 의존하는 것을 금지하며, `.because("부트스트랩 시더도 UseCase 인터페이스만 주입한다(구체 서비스 금지)")`. 그래서 `AdminSeeder`는 `AdminCreateService`가 아니라 `AdminCreateUseCase`·`AdminUsernameExistsQueryUseCase` **인바운드 포트만** 주입받는다(유스케이스 분리 전 포트 이름은 `AdminCommandUseCase`·`AdminQueryUseCase`).

### `FileResponse` — 4개 컨텍스트가 공유하므로 `common`에 둔다

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/common/response/FileResponse.java`
→ 클래스 `FileResponse`

업로드 파일 정보 응답(중첩 표현 계약). 배너·이벤트·버그리포트·랭크 **4개 컨텍스트**의 Response에 중첩되므로 특정 컨텍스트가 아니라 `common`에 둔다. 각 컨텍스트의 `*Result`는 파일 식별자·파일명·URL을 **평면으로 투영**하므로, 컨트롤러가 그 세 값으로 이 record를 조립한다 — **파일을 다시 조회하지 않는다.**

### `ShopBusinessHourResponse.from` — 도메인 enum 파생 표시명은 웹 어댑터가 푼다

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/response/ShopBusinessHourResponse.java`
→ `from(ShopBusinessHourResult)`

챕터 06 — 요일 표시명(`description`)처럼 **도메인 enum에서 파생되는 값**은 이 record의 `from(ShopBusinessHourResult)`가 풀어 담는다. 표현 계약 조립이 웹 어댑터로 내려왔으므로 QueryService는 `ShopBusinessHourResult`를 그대로 반환한다.

### `ShopOrderNoticeAdminApiController` — 승인 엔드포인트가 없고 경로에 가게 ID를 남긴 이유

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/ShopOrderNoticeAdminApiController.java`
→ 클래스 `ShopOrderNoticeAdminApiController`

주문안내 검수 관리자 API. **승인/반려 엔드포인트가 없다** — 주문안내는 승인 절차 없이 즉시 반영되므로 검수 대기 상태가 존재하지 않고, 관리자가 할 수 있는 것은 사후 게시중단과 그 해제뿐이다.

경로에 가게 ID를 그대로 둔다(`ShopNoticeAdminApiController`는 전역 `noticeId`로 평탄화했다). 주문안내는 **가게당 1건**이라 `shopId` 자체가 자원 식별자이므로 평탄화할 것이 없고, ceo·web 경로와 같은 형태를 유지해 세 앱의 URL을 대조하기 쉽게 한다.

### `ShopNoticeAdminApiController` — 경로 평탄화와 IDOR 위험 부재

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/ShopNoticeAdminApiController.java`
→ 클래스 `ShopNoticeAdminApiController`

점주 공지 검수 관리자 API. **경로에 가게 ID가 없다** — 관리자는 전체 공지를 가로질러 검수하므로 `noticeId`(전역 유니크 PK) 단독으로 대상을 특정한다("컨트롤러 미사용 `@PathVariable` 경로 평탄화 규칙"). 소유권 검증 자체가 관리자에게는 적용되지 않으므로, **평탄화가 검증 생략으로 이어지는 IDOR 위험도 없다.**

### `ShopMenuCollectionImageAdminApiController` — `ProductApprovalApiController`와 같은 형태를 유지

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/ShopMenuCollectionImageAdminApiController.java`
→ 클래스 `ShopMenuCollectionImageAdminApiController`

메뉴모음컷 검수 관리자 API. 점주가 올린 메뉴모음컷을 승인·반려한다. 승인하면 그 즉시 손님 화면 최상단에 노출되므로 **검수 대상은 이미지의 내용**이다 — 순서 변경·삭제는 점주가 승인 없이 즉시 수행하며 이 API를 타지 않는다.

`ProductApprovalApiController`와 **같은 형태**(상태 필터 목록 + `PATCH approve`/`reject`)를 유지한다 — 관리자 검수 화면이 탭만 바꿔 같은 조작을 하기 때문이다.

### `ProductApprovalApiController` — 승인요청 3종이 컨트롤러 하나를 공유하는 이유

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/product/adapter/in/web/ProductApprovalApiController.java`
→ 클래스 `ProductApprovalApiController`

메뉴 이미지·채식·사장님 추천 승인요청 검수 API. **승인요청 3종이 컨트롤러 하나를 공유한다.** 검수 유형마다 컨트롤러를 새로 만들면 관리자 검수 화면이 탭마다 다른 곳을 호출해야 하고, 공통 요청·응답 계약(상태 필터·반려 사유·페이징)이 유형별로 갈리기 시작한다.

### `StorePriceVerificationAdminApiController` — HTTP 경로(`shops`)와 자바 패키지(`product`)가 갈리는 것은 의도

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/product/adapter/in/web/StorePriceVerificationAdminApiController.java`
→ 클래스 `StorePriceVerificationAdminApiController`

경로가 `/api/shops`인 이유는 요청이 **가게 단위로 접수**되기 때문이다(테이블명 `SHOP_STORE_PRICE_VERIFICATION`과 같은 근거). 반면 **자바 패키지는 `product`**다 — 애그리거트·도메인 서비스·query DAO가 모두 product 컨텍스트 소유이고, 승인이 실제로 쓰는 대상이 `PRODUCT_PRICE`이기 때문이다. **경로와 패키지가 갈리는 것은 의도된 것**이며, 분기 근거는 `StorePriceVerificationService`의 Javadoc이 상세히 설명한다.

**목록과 상세가 모두 필요하다.** 검수의 실질은 가격표 이미지 한 장과 신고된 매장가 N건을 한 줄씩 맞춰 보는 **대조**이며, 요청 1건에 메뉴가 N건 달려 목록에 펼치면 페이징이 깨진다. 목록은 판정 전 훑어보기(가게·상태·항목 수·가격표 이미지)를, 상세는 판정 근거(메뉴별 앱 가격 대 신고 매장가)를 담당한다.

### `StorePriceVerificationDetailResponse` — 상세를 목록과 분리한 이유

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/product/adapter/in/web/response/StorePriceVerificationDetailResponse.java`
→ 클래스 `StorePriceVerificationDetailResponse`, 컴포넌트 `items`

검수 판정에 필요한 모든 근거를 한 응답에 담는다. 상세가 목록과 별도로 필요한 이유는 검수의 실질이 **메뉴별 대조**라는 데 있다 — 이 대조표 없이는 승인 버튼을 누를 근거가 없다. 목록에 항목을 펼치면 요청 1건이 N행으로 부풀어 페이징이 깨지므로 상세로 분리했다. `items`는 **접수 순서를 유지한다** — 점주가 가격표에 적은 순서와 같아 대조가 쉽다.

### `StorePriceVerificationListItemResponse` — 목록이 담는 것과 담지 않는 것

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/product/adapter/in/web/response/StorePriceVerificationListItemResponse.java`
→ 컴포넌트 `priceListFileUrl`, `itemCount`

`priceListFileUrl`을 목록에 담는다 — 가격표 이미지가 검수의 유일한 근거이므로 검수자가 목록에서 곧바로 열어볼 수 있어야 한다(사장님 추천 요청이 메뉴 이미지를 목록에 담는 것과 같은 이유). `itemCount`만 담고 항목 자체는 담지 않는다 — 요청 1건에 메뉴가 N건 달려 목록에 펼치면 페이징이 무의미해진다. 메뉴별 대조는 상세 조회의 몫이다.

### `ProductImageChangeRequestItemResponse` / `ShopMenuCollectionImageRequestItemResponse` — fileId가 아니라 URL을 담는 이유

**대상**:
`backend/admin-api/src/main/java/com/tastyhouse/adminapi/product/adapter/in/web/response/ProductImageChangeRequestItemResponse.java` → 클래스 `ProductImageChangeRequestItemResponse`
`backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/response/ShopMenuCollectionImageRequestItemResponse.java` → 클래스 `ShopMenuCollectionImageRequestItemResponse`, 컴포넌트 `shopName`

파일 식별자 대신 **표시용 URL**을 담는다 — 검수자가 이미지를 눈으로 확인해야 하고, 프론트엔드가 `fileId`로 URL을 조립할 공식 경로가 없다. 메뉴모음컷 쪽이 `shopName`을 함께 담는 이유는 가게 식별자만으로는 검수자가 어느 가게 요청인지 판단할 수 없기 때문이다.

### `ProductVegetarianRequestItemResponse` / `ProductRepresentativeRequestItemResponse` — 목록에서 판정 가능해야 한다

**대상**:
`backend/admin-api/src/main/java/com/tastyhouse/adminapi/product/adapter/in/web/response/ProductVegetarianRequestItemResponse.java` → 컴포넌트 `ingredients`, `description`
`backend/admin-api/src/main/java/com/tastyhouse/adminapi/product/adapter/in/web/response/ProductRepresentativeRequestItemResponse.java` → 컴포넌트 `imageUrl`

채식 요청은 `ingredients`·`description`을 목록에 함께 담는다 — 그것이 검수의 유일한 근거이므로 검수자가 상세를 다시 열지 않고 판정할 수 있어야 한다. 사장님 추천 요청은 같은 이유로 `imageUrl`을 담는다 — 대표 메뉴는 가게 상단에 사진으로 노출되므로 사진이 검수의 실질적 근거다.

### `StorePriceVerificationItemResponse` — 대조표 한 줄의 구성과 두 가격의 성격 차이

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/product/adapter/in/web/response/StorePriceVerificationItemResponse.java`
→ 컴포넌트 `deliveryPrice`, `storePrice`

`deliveryPrice`(현재 앱 노출가)와 `storePrice`(점주가 신고한 매장가)를 **나란히** 담는 것이 이 record의 존재 이유다. 검수자는 가격표 이미지의 금액이 `storePrice`와 맞는지, 그리고 그 값이 앱 가격과 비교해 타당한지를 함께 본다.

`deliveryPrice`는 **조회 시점의 현재 값**이라 요청 접수 시점과 다를 수 있다. 반면 `storePrice`는 **요청 시점에 박제된 값**이며 승인 시 그대로 반영된다 — 검수자가 보지 않은 값이 승인되지 않게 하려는 설계다.

### `ShopDeliveryAreaAdjustmentListItemResponse` — 목록에 중첩 근거를 담지 않는다

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/response/ShopDeliveryAreaAdjustmentListItemResponse.java`
→ 클래스 `ShopDeliveryAreaAdjustmentListItemResponse`

배달지역 조정 신청 목록 항목(검수 화면). 중첩 사유·동의서는 담지 않는다 — 상세 조회에서 본다.

### `ShopDetailResponse.from` — 팩토리가 Result 외에 URL을 별도로 받는 이유

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/response/ShopDetailResponse.java`
→ `from(ShopManagementDetailResult, String thumbnailImageUrl)`

썸네일 URL은 `ShopManagementDetailResult`에 없다 — **가게 상세와 이미지가 서로 다른 읽기 포트에 있어** QueryService가 두 번 조회해 합친다. 그래서 이 팩토리만 Result 한 개가 아니라 조회된 URL을 별도 인자로 받는다(미등록이면 `null`).

### `ShopRiderGuideDetailResponse.from` — 중첩 응답 조립 위치

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/response/ShopRiderGuideDetailResponse.java`
→ 클래스 `ShopRiderGuideDetailResponse`, `from(...)`

관리자 검수 화면용 라이더 안내 단건 조회 응답. 문구·픽업 위치와 함께 **최근 변경 이력**을 내려준다. 중첩 응답(픽업 위치·변경 이력)은 이 팩토리에서 조립한다 — 픽업 위치는 미설정이면 `null`이 되며, 이력은 **별도 조회 결과라 인자로 받는다.**

### `ShopRiderPickupLocationResponse.from` — null이 폴백 상태의 판정 신호다

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/response/ShopRiderPickupLocationResponse.java`
→ `from(ShopRiderGuideResult)`

픽업 위치가 미설정이면 `null`을 반환해, 프론트가 **"가게 실주소로 폴백" 상태임을 한 필드로 판정**하게 한다. 빈 객체나 기본 좌표로 채우면 이 판정이 불가능해진다.

### `EventDetailResponse.toFileResponse` — join 결과로 조립하되 참조 무결성 깨짐은 기존 동작 보존

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/event/adapter/in/web/response/EventDetailResponse.java`
→ `toFileResponse(Long fileId, String fileName, String imageUrl)`

상세용 — DAO가 join으로 함께 가져온 파일명·URL로 조립한다(**추가 조회 없음**). `fileId`가 없으면(파일 미등록) `null`을 그대로 반환하되, **`fileId`는 있는데 left join이 URL을 못 찾았다면(참조 무결성 깨짐) 과거 `fileService.findFileResponse` 호출 시의 `FILE_NOT_FOUND` 동작을 그대로 보존한다** — 썸네일·배너는 필수 자산이므로 조용히 `null`을 내려보내지 않는다.

### `EventListItemResponse.toFileResponse` / `BugReportDetailResponse.toFileResponses` — 목록은 추가 조회 없이 join 결과로 조립

**대상**:
`backend/admin-api/src/main/java/com/tastyhouse/adminapi/event/adapter/in/web/response/EventListItemResponse.java` → `toFileResponse(Long, String, String)`
`backend/admin-api/src/main/java/com/tastyhouse/adminapi/bug/adapter/in/web/response/BugReportDetailResponse.java` → `toFileResponses(List<BugReportImageResult>)`

DAO가 join으로 함께 가져온 파일명·URL로 조립한다(추가 조회 없음). 목록용 이벤트는 `fileId`가 없으면 `null`을 그대로 반환한다(상세와 달리 `FILE_NOT_FOUND` 보존 대상이 아니다).

### `OrderDetailResponse.toPaymentStatusName` — 승격 이전 동작(null) 보존

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/order/adapter/in/web/response/OrderDetailResponse.java`
→ `toPaymentStatusName(OrderPaymentResult)`

결제 상태 이름 — 결제가 없거나 상태가 비어 있으면 `null`이다. Response 승격 이전 서비스 동작을 그대로 보존한 것으로, 빈 문자열이나 기본 상태명으로 바꾸면 프론트 분기가 달라진다.

### `MemberSummaryResponse.from` — 제보자 미조회 시 null 보존

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/bug/adapter/in/web/response/MemberSummaryResponse.java`
→ `from(MemberWithProfileImageResult)`

제보자 회원이 조회되지 않으면 `null`을 그대로 반환한다(Response 승격 이전 서비스 동작 보존).

### `ShopApiController.createShop` / `assignCeo` / `revokeCeo` — 등록 POST 규칙 예외와 인증 주체 전달

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/ShopApiController.java`
→ `createShop(...)`, `assignCeo(...)`, `revokeCeo(...)`

- `createShop`: `ceoId`를 함께 지정하면 **접근권한 부여 이력이 남으므로** 조치한 관리자를 인증 주체(`AdminUserDetails`)에서 얻어 함께 넘긴다 — 요청·응답 계약은 변하지 않는다.
- `assignCeo`: 리소스 등록이 아니라 **관계 설정(상태전이)**이므로 등록 POST의 "생성된 id 반환" 규칙 적용 대상이 아니며 `Void`를 반환한다.
- `revokeCeo`: 해제 이후 그 점주의 해당 가게 관리 호출은 **전부 403**이 된다.

### `ShopCeoAssignRequest` — 배정에는 본문이 있고 해제에는 없는 이유

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/request/ShopCeoAssignRequest.java`
→ 클래스 `ShopCeoAssignRequest`

배정은 **개인정보처리시스템 접근권한 부여**이므로 대상 점주가 반드시 지정돼야 한다. 해제는 대상이 "현재 배정된 점주"로 이미 정해져 있어 본문이 없다(별도 `DELETE` 엔드포인트).

### `ShopMenuCollectionImageSearchRequest` / `ProductApprovalSearchRequest` / `StorePriceVerificationSearchRequest` — 상태 필터는 `String`으로 받는다

**대상**:
`backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/request/ShopMenuCollectionImageSearchRequest.java` → 컴포넌트 `status`
`backend/admin-api/src/main/java/com/tastyhouse/adminapi/product/adapter/in/web/request/ProductApprovalSearchRequest.java` → 컴포넌트 `status`
`backend/admin-api/src/main/java/com/tastyhouse/adminapi/product/adapter/in/web/request/StorePriceVerificationSearchRequest.java` → 컴포넌트 `status`

`status`는 도메인 enum 경계 규칙에 따라 HTTP 경계에서 `String`으로 받고 **Service가 승격**한다. **지정하지 않으면 상태 무관 전체를 조회**한다.

### `ReviewBlindRequestSearchRequest` — `allowableValues`를 수동 명시하는 이유

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/review/adapter/in/web/request/ReviewBlindRequestSearchRequest.java`
→ 컴포넌트 `status`, `reason`

`status`/`reason`은 도메인 enum 경계 규칙에 따라 HTTP 경계에서 `String`으로 받고 Service에서 승격한다. **`String` 파라미터는 Swagger가 enum 스키마를 자동 생성하지 못하므로 후보값을 `allowableValues`로 수동 명시한다.**

### `ShopRiderVisitGuideRevisionRequest` — 수정 요청 조치는 문구를 바꾸지 않는다

**대상**: `backend/admin-api/src/main/java/com/tastyhouse/adminapi/shop/adapter/in/web/request/ShopRiderVisitGuideRevisionRequest.java`
→ 클래스 `ShopRiderVisitGuideRevisionRequest`

라이더 안내 문구 수정 요청 조치. **문구는 그대로 두고 이력만 남긴다** — 삭제 조치(`ShopRiderVisitGuideDeleteRequest`)와 달리 문구 자체는 유지된다.

## 결정 경위

<a id="decision-0093"></a>

### 0093. admin 역할은 매 요청 DB로 재확인한다

- 상태: 채택
- 결정 커밋: (커밋 후 기입)
- 대체한 결정: —

#### 맥락

공유 `JwtAuthenticationFilter`는 JWT의 `auth` claim을 그대로 권한으로 쓰고 DB를 보지 않는다. 그래서 운영자가 `ADMIN` 테이블을 직접 UPDATE해 최고관리자를 강등·비활성화해도(역할·상태 변경 API가 아직 없어 이것이 유일한 경로다) 이미 발급된 access 토큰은 만료(1시간)까지 이전 권한으로 통과했다. 게다가 `AdminTokenService#refresh`가 새 토큰의 권한을 옛 refresh 토큰의 claim에서 복사해, 강등된 최고관리자가 refresh 토큰 유효 기간(7일, 30일) 동안 권한을 이어 갈 수 있었다.

#### 이전 규칙

- 인가 근거: 토큰 claim의 역할 문자열.
- refresh: 계정 존재·ACTIVE만 DB로 확인하고, 권한은 옛 refresh 토큰 claim에서 복사.

#### 결정

| 항목 | before | after |
|---|---|---|
| 인가 근거 | claim의 역할 | claim과 DB 현재 역할이 일치하는 claim(`AdminRoleRevalidationFilter`, admin-api 전용) |
| 강등·비활성·삭제·승격 반영 | access 토큰 만료 후(최대 1시간), refresh로 무기한 연장 가능 | 다음 요청부터 401 `AUTH_REQUIRED`, 재로그인 필요 |
| refresh 권한 출처 | 옛 refresh 토큰 claim | DB 현재 역할 |

#### 근거

| 기준 | A. 매 요청 DB 재확인(채택) | B. 토큰 무효화(버전·블랙리스트) | C. access 토큰 만료 단축 |
|---|---|---|---|
| 반영 시점 | 다음 요청 즉시 | 버전을 올렸을 때만 즉시 | 만료 시간만큼 늦음 |
| DB 직접 UPDATE | 반영됨 | 반영 안 됨(버전을 올리는 코드를 거치지 않음) | 만료 후 반영 |
| 요청당 비용 | `ADMIN` PK 조회 1회 | 버전 조회 1회 | 없음 |
| 스키마 변경 | 없음 | 컬럼 또는 Redis 키 | 없음 |

B는 A와 비용이 같으면서 "역할을 바꾸는 코드가 버전을 올려야 한다"는 의무를 남기는데, 지금 강등 경로(DB 직접 수정)는 그 의무를 지키지 못한다. C는 남은 유지 시간을 줄일 뿐 0으로 만들지 못한다. 승격도 401로 처리하는 것은 토큰 밖에서 권한을 조용히 넓히지 않기 위해서다. 403이 아니라 401인 이유는 admin 프론트가 401에서 로그인 화면으로 보내 재로그인으로 회복되기 때문이다(403이면 토큰 만료까지 모든 화면이 막힌다).

#### 결과·감수한 손실

- 관리자 요청마다 PK 조회 1회가 늘어난다. 캐시는 즉시 반영 목표와 충돌해 두지 않는다.
- 배포 직후 claim과 DB 역할이 다른 기존 토큰(예: `ROLE_ADMIN` claim으로 발급된 최고관리자 토큰)은 한 번 401을 받고 재로그인해야 한다.
- 필터 안의 DB 조회 실패는 요청 거부(fail-closed)다. 상태코드는 `/error` 디스패치 경로에 따라 500 또는 401이고, 어느 쪽이든 권한은 새지 않는다.
