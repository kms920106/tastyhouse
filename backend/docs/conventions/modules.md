# backend 컨벤션 — 모듈 구조·등록·경계

> 다루는 범위: 모듈 지도, 모듈 등록(스캔), 앱 모듈 경계, 컴포지션 루트, infrastructure 패키지·계층 방향, api 공용 플럼빙, 시크릿 로딩.
> 이 문서는 [`backend/CLAUDE.md`](../../CLAUDE.md)의 라우팅 표에서 연결되는 상세판입니다. 다른 주제의 규칙은 같은 폴더의 다른 문서에 있습니다.

## 모듈 지도 (모듈 재편 완료 + application 모듈 통합 + external 분리 + 앱 모듈 재분리)

**모듈은 40개이고(`settings.gradle` include 39줄 + 암묵 `infrastructure` 컨테이너), 경계는 "계층 × 앱" 2차원이다.** 어느 파일을 어디에 둘지 헷갈리면 여기서 시작한다(배치 기준의 근거는 아래 [모듈 경계 규칙](#모듈-경계-규칙-계층--앱-2차원--기술별-infrastructure)).

> **`infrastructure:jpa`와 `infrastructure:persistence`는 다르다.** JPA·QueryDSL 코드 전부(엔티티·쓰기 어댑터·조회 DAO·`LayerRulesTest` 등 가드 테스트)는 **`infrastructure:jpa`**(디렉터리 `infrastructure/jpa/`, 자바 패키지 `com.tastyhouse.infrastructure.jpa..`, 진입 설정 `JpaModuleConfig`)에 있다. `infrastructure:persistence`는 **자바 코드 없는 조립 모듈**로, `runtimeOnly project(':infrastructure:jpa')` + `runtimeOnly project(':infrastructure:mysql')`을 묶고 `application-persistence.yml`(`application-mysql.yml`·`application-jpa.yml` import만)을 갖는다. 4앱은 `runtimeOnly ':infrastructure:persistence'` 한 줄로 둘을 받는다. 상세는 `infrastructure/jpa/AGENTS.md`·`infrastructure/persistence/AGENTS.md` ([결정 0047](../../infrastructure/jpa/AGENTS.md#decision-0047)).

```
실행 앱 4 (bootJar)      web-api      admin-api      ceo-api      batch-module
   │  컨트롤러/@Scheduled 트리거 + request/ + config·security 정책 + 부트스트랩
   ↓
application 5            application-core  ← 2개 앱 이상이 쓰는 것 + 리스너·@Configuration + 모든 port.out 계약
                         web-application  admin-application  ceo-application  batch-application
                                             ← 앱 하나만 쓰는 것(UseCase·Command·오케스트레이터·앱 전용 도메인 서비스·앱 전용 SPI 포트)
                         자바 패키지는 전부 com.tastyhouse.application 하나다(5모듈이 split package로 나눠 쓴다).
                         앱 소속은 마커 애노테이션이 아니라 "어느 Gradle 모듈에 있는가"가 표현한다
   │  앱 모듈: <ctx>/port/in/(UseCase + Command) + <ctx>/service/(CQRS·앱 전용 도메인 서비스) + 앱 전용 <ctx>/port/out/(SPI)
   │  코어:    <ctx>/port/out/(읽기 계약·write 포트·Command 반환 Result) + <ctx>/service/(공유 도메인 서비스) + <ctx>/listener/ + shared/**
   │  ※ <ctx>/response/ 는 application에 없다 — Response record는 3개 api 모듈이 소유한다
   │  ※ 앱 간 수평 의존은 컴파일러가 막는다 — 앱 모듈끼리는 서로를 의존하지 않고, 코어는 앱 모듈을 모른다
   ↓                                    ※ infrastructure를 컴파일 클래스패스에 두지 않는다
                                        ※ api-common-module 의존도 없다
도메인                   domain               모델·VO·이벤트 타입·포트 없는 순수 계산기/정책 (프레임워크-프리)
                         ※ write 포트·출력 포트·포트 주입 도메인 서비스는 application에 있다
   ※ 읽기 계약({Ctx}QueryPort · *Result · *SearchCondition)은 전부 위 application-core가 소유한다
     (패키지는 com.tastyhouse.application..port.out)
   ↑ 구현
아웃바운드 어댑터 18      infrastructure:jpa          JPA 어댑터(XxxPersistenceAdapter가 XxxLoadPort·XxxSavePort 구현) + QueryPort 구현 DAO
                                                     ※ notice 쓰기·조회는 JPA(@Primary) — web·admin에선 아래 :mybatis 구현도 함께 뜨지만 주입되지 않는다
                                                     ※ domain은 implementation으로만 의존(앱으로 새지 않음) — query DAO는 domain-free
(driven)                 infrastructure:mybatis      MyBatis 어댑터(notice 레거시 구현 — 쓰기+조회, web-api·admin-api 의존). 같은 포트를 JPA와 함께 구현하고 @Primary(JPA) 쪽만 주입
                         infrastructure:mysql        MySQL 드라이버·HikariCP·datasource 설정(application-mysql.yml) — 자바 코드 없음, persistence가 조립
                         infrastructure:redis        Redis 연결·템플릿 + rate limiting
                         infrastructure:restclient   외부 연동 HTTP 코어 — RestClient customizer만 (예외·에러코드 없음, 파일 저장 무관)
                                                     ※ 포트를 구현하지 않지만 벤더가 쓰는 기술 코어라 이 칸에 둔다
                           ├ :firebase   Firebase Storage 파일 저장      (앱이 아니라 :file-storage가 의존)
                           ├ :aws-s3     S3(파일 저장)                    (의존하는 앱 없음 — 컴파일만 검증)
                           ├ :aws-ses    SES(메일)                        (의존하는 앱 없음 — 컴파일만 검증)
                           ├ :aws-sns    SNS(SMS)                         (의존하는 앱 없음 — 컴파일만 검증)
                           ├ :kakao-oauth    카카오 로그인 벤더 구현    (앱이 아니라 :oauth가 의존)
                           ├ :naver-oauth    네이버 로그인 벤더 구현    (앱이 아니라 :oauth가 의존)
                           ├ :apple-oauth    애플 로그인 벤더 구현      (앱이 아니라 :oauth가 의존)
                           ├ :facebook-oauth 페이스북 로그인 벤더 구현  (앱이 아니라 :oauth가 의존)
                           ├ :tosspayments Toss 결제 벤더 구현            (앱이 아니라 :pg가 의존)
                           ├ :javamail   JavaMail(SMTP) 메일 발송        (앱이 아니라 :mail이 의존)
                           ├ :solapi     Solapi SMS 발송                 (앱이 아니라 :sms가 의존)
                           ├ :bbq        BBQ 메뉴 수집·원격 이미지        (batch)
                           └ :admdongkor 행정동 경계 GeoJSON 수집          (batch)
조립 6                   도메인 포트를 구현하지 않는 컴포지션 루트 조각. 앱이 DB·외부 연동을 쓸 때 직접 의존하는 좌표
(전부 코드 없는 스타터)    ├ :persistence  DB — jpa·mysql 조립                            (4개 앱 전부)
                           ├ :file-storage 파일 저장 — firebase 조립                      (4개 앱 전부)
                           ├ :oauth        소셜 로그인 — 벤더 4종 조립                    (web)
                           ├ :pg           결제 PG — tosspayments 조립                    (web·admin·batch)
                           ├ :mail         메일 — javamail 조립                           (web)
                           └ :sms          SMS — solapi 조립                              (web)
공유                     security-core  security-module  api-common-module  logging-module
테스트 전용               cross-app-integration-test   두 앱 bootJar(web·admin)를 자식 프로세스로 띄워 교차 앱 경합을 HTTP로 검증. 프로젝트 의존 0
```

- **`infrastructure:jpa`는 `domain`을 `implementation`으로 의존한다 — 쓰기 어댑터는 도메인 모델을 직접 다루고, 조회 DAO는 domain-free다.** `infrastructure/jpa/build.gradle`의 프로젝트 의존은 `implementation project(':domain')` + `implementation project(':application-core')`이다. `api`가 아니라 `implementation`이므로 domain이 jpa를 거쳐 앱 컴파일 클래스패스로 새어 나가지 않는다(presentation이 domain을 모르게 하는 절단 유지). 쓰기 경로는 `application/<ctx>/port/out/write/XxxLoadPort`·`XxxSavePort`(도메인 타입 시그니처)를 jpa `XxxPersistenceAdapter`가 직접 구현하고, JpaEntity ↔ Domain 변환은 jpa `XxxMapper`가 맡는다. 도메인 ↔ 엔티티 사이에 State record·StatePort·Store 같은 중간 계층을 두지 않는다 — 애그리거트 하나를 저장하려고 파일 5개(State·StatePort·Store·StateMapper·StatePortImpl)를 거치는 비용이 얻는 격리보다 크기 때문이다([결정 0031](../../infrastructure/jpa/AGENTS.md#decision-0031)). 조회 DAO(`..query..`)와 봉인 조회 어댑터 3개의 domain 의존은 `backend/infrastructure/jpa/src/test/java/com/tastyhouse/infrastructure/jpa/architecture/LayerRulesTest.java`의 `queryShouldNotDependOnDomain`이 막는다. 규칙 전문은 아래 [도메인 모델 / JPA 엔티티 분리 규칙](persistence.md#도메인-모델--jpa-엔티티-분리-규칙-선별-적용-persistence는-infrastructure-module로)의 "persistence domain 재허용" 항목.
- **조립 6모듈은 `infrastructure/` 디렉터리에 있지만 아웃바운드 어댑터가 아니다.** 도메인 포트를 하나도 구현하지 않고, "이 앱에 어떤 벤더를 싣는가"만 결정한다. 여섯 모두 자바 코드가 없고 구현 모듈을 `runtimeOnly`로 묶어 앱에 노출하는 것만 한다. 일부 앱에만 필요한 서비스(`MailVerificationService`·`SmsVerificationService`)는 조립 모듈이 아니라 `web-application`이 `@Service`로 등록하고, web·admin·batch가 함께 쓰는 PG 라우터(`PgPaymentGatewayRouter`)는 코어 `application-core`가 `@Service`로 등록한다. 물리적으로 `backend/starter/`로 옮기지 않은 것은 컴파일·런타임에서 새로 막아 주는 것이 없기 때문이다.
- **조립 모듈의 벤더 전환은 세 곳을 함께 바꾼다**: 스타터 `build.gradle`의 `runtimeOnly` 대상, 그 모듈 yml의 `spring.config.import`, `provider` 값. 각 모듈은 벤더를 하나만 싣기 때문에 `provider` 값만 바꾸면 켤 수 있는 벤더가 없어 기동이 실패한다. 절차는 `infrastructure/{file-storage,mail,sms}/AGENTS.md`의 "벤더 전환 절차"에 있다.
- **실행 단위는 4개다.** 라이브러리 모듈이 늘거나 줄어도 **bootJar 산출물 이름·경로는 불변**이다(`{web-api,admin-api,ceo-api,batch-module}/build/libs/{모듈}-0.0.1-SNAPSHOT.jar`). 배포 스크립트는 영향받지 않는다.
- **infrastructure 모듈의 자바 패키지는 모듈명을 따른다**: 코드가 있는 17모듈 모두 루트가 `com.tastyhouse.infrastructure.{모듈명의 하이픈을 점으로}`다(`jpa`→`.jpa`, `kakao-oauth`→`.kakao.oauth`). 규칙 전문은 아래 [infrastructure 패키지 규칙](#infrastructure-패키지-규칙-루트--모듈명). **application 5모듈은 자바 패키지가 `com.tastyhouse.application` 단일 루트다** — 5모듈이 이 한 패키지를 split package로 나눠 쓰므로 패키지만 봐서는 앱 소속을 알 수 없고, 소속은 Gradle 모듈이 표현한다(아래 [앱 모듈 경계 규칙](#앱-모듈-경계-규칙-앱-마커-제거--앱-소속은-gradle-모듈이-표현한다)). **`security-core`와 `security-module`도 둘 다 `com.tastyhouse.security..`를 쓴다**(split package).
- **application 5모듈 — 어느 모듈에 둘지는 "몇 개 앱이 쓰는가"로 정한다**: 앱 하나만 쓰는 UseCase·Command·서비스·SPI 포트는 `{web,admin,ceo,batch}-application`, 2개 앱 이상이 쓰는 도메인 서비스와 리스너·`@Configuration`·`port.out` 계약은 코어 `application-core`에 둔다. 앱 모듈은 `api project(':application-core')`로 코어를 노출하고, 실행 앱은 `implementation project(':application-core')` + `implementation project(':{앱}-application')` 두 줄을 갖는다. 상세는 아래 [앱 모듈 경계 규칙](#앱-모듈-경계-규칙-앱-마커-제거--앱-소속은-gradle-모듈이-표현한다).
- **어느 모듈의 AGENTS.md를 읽어야 하나**: 컨트롤러·인증 필터를 고치면 `{앱}-api/AGENTS.md`, 유스케이스·서비스를 고치면 `application-core/AGENTS.md`(5모듈 공통 규칙 정본)와 `{앱}-application/AGENTS.md`(앱 모듈 요약), 쿼리·엔티티는 `infrastructure/jpa/AGENTS.md`(DB 접속·드라이버·커넥션 풀은 `infrastructure/mysql/AGENTS.md`, jpa·mysql 조립은 `infrastructure/persistence/AGENTS.md`, notice 쓰기·조회의 JPA·MyBatis 공존과 `@Primary` 전환은 `infrastructure/mybatis/AGENTS.md`), 불변식은 `domain/AGENTS.md`, JWT 토큰 발급/검증·토큰 저장소 **포트**는 `security-core/AGENTS.md`(Redis 구현은 `infrastructure/redis/AGENTS.md`), 서블릿 인증 필터·EntryPoint는 `security-module/AGENTS.md`.
- **`security-core`와 `security-module`을 나누는 이유 (application의 서블릿 스택 오염 절단)**: 서블릿 결합 타입(JWT 인증 필터 `OncePerRequestFilter` 상속·`JwtAuthenticationEntryPoint`·`JwtAccessDeniedHandler`, `starter-web` 의존)과 서블릿-프리 타입이 한 모듈에 있으면, application 계층이 그 모듈을 의존하는 순간 컴파일 클래스패스가 서블릿 스택으로 오염된다(ArchUnit `applicationMustBeServletFree`는 소스 import만 검사해 클래스패스 오염을 막지 못한다). 그래서 서블릿-프리 타입(`JwtTokenProvider`·`JwtPrincipal`·`JwtPrincipalFactory`·`JwtProperties`·`TokenType`, 토큰 저장소 포트 3종 — `RefreshTokenRepository`·`BlacklistRepository`·`SocialTempTokenRepository`(소셜 4종은 enum `SocialTempTokenProvider` 키 접두사로 구분))은 `security-core`에, 서블릿 결합 타입(`SecurityModuleConfig`·`JwtAuthenticationFilter`·`JwtAuthenticationEntryPoint`·`JwtAccessDeniedHandler`)은 `security-module`에 두고, `security-module`은 `api project(':security-core')`로 재노출한다. `{web,admin,ceo}-application`은 `security-core`만 의존하고(`batch-application`도 `implementation project(':security-core')`를 선언하지만 실제 사용처는 0건이다), `{admin,ceo}-application`은 `spring-boot-starter-security` 대신 `spring-security-core`만 쓴다. `{web,admin,ceo}-api`는 `security-module`을 의존하며 `security-core`를 전이로 받는다. 토큰 저장소는 계약만 `security-core`에 있고 구현은 `infrastructure:redis`의 `token` 패키지에 있으며, 앱 `ModuleScanConfig`의 `com.tastyhouse.infrastructure` 스캔이 등록한다([결정 0019](../../security-core/AGENTS.md#decision-0019)). 상세는 [모듈 경계 규칙](#모듈-경계-규칙-계층--앱-2차원--기술별-infrastructure) 아래 의존 그래프와 `security-core/AGENTS.md`·`security-module/AGENTS.md` 참고.

## 모듈 등록 컨벤션 (auto-configuration — 챕터 02)

**어떤 라이브러리 모듈도 스스로를 등록하지 않는다.** `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`는 0개이고, 각 앱 부트스트랩의 static 중첩 `ModuleScanConfig`가 라이브러리 모듈 패키지를 **문자열로** 스캔한다. 제목의 "auto-configuration"은 다른 문서가 이 앵커를 링크하므로 남겨 둔 이름이다([결정 0038](../../AGENTS.md#decision-0038)).

| 항목 | 현재 규칙 |
|---|---|
| 라이브러리 모듈을 활성화하는 주체 | 각 앱 부트스트랩의 static 중첩 `ModuleScanConfig` |
| imports 파일 | **0개** |
| 설정 클래스 | `{Xxx}ModuleConfig` (`@Configuration(proxyBeanMethods = false)`, 스캔 없음) 14개 — 등록할 것이 없는 모듈은 만들지 않는다 |
| 특정 모듈 끄기 | 그 앱 `ModuleScanConfig`의 목록에서 패키지를 뺀다(`spring.autoconfigure.exclude`는 쓰지 않는다) |
| 빈 존재 조건(`@ConditionalOnBean`/`@ConditionalOnMissingBean`) | **사용 금지** — 일반 `@Configuration`에서는 처리 순서에 좌우돼 조용히 틀린다 |
| 환경 조건(`@ConditionalOnWebApplication`/`@ConditionalOnProperty`) | 사용 가능(환경으로 판정하므로 일반 설정에서도 정확하다) |

**앱별 스캔 목록** (`com.tastyhouse.` 생략) — 부트스트랩 안의 `ApplicationLayerScanConfig` 옆에 두 번째 중첩 클래스로 둔다.

```java
@Configuration(proxyBeanMethods = false)
@ComponentScan(basePackages = {
    "com.tastyhouse.infrastructure",
    "com.tastyhouse.security",
    "com.tastyhouse.logging",
    "com.tastyhouse.apicommon.ratelimit",
    "com.tastyhouse.apicommon.exception",
    "com.tastyhouse.apicommon.identifier"
})
static class ModuleScanConfig {
}
```

| 앱 | basePackages |
|---|---|
| web-api | `infrastructure` · `security` · `logging` · `apicommon.ratelimit` · `apicommon.identifier` |
| admin-api · ceo-api | `infrastructure` · `security` · `logging` · `apicommon.ratelimit` · `apicommon.exception` · `apicommon.identifier` |
| batch-module | `infrastructure` · `logging` |

- **왜 `@Import(XxxModuleConfig.class)`가 아니라 문자열 스캔인가**: 앱은 infra 모듈을 `runtimeOnly`로 의존해 그 클래스를 컴파일 시점에 볼 수 없다. `@Import`하려면 `implementation`으로 올려야 하고, 그 순간 헥사고날 컴파일 게이트(컨트롤러가 `com.tastyhouse.infrastructure..`를 import하면 컴파일 에러)가 사라진다. 패키지 이름 문자열은 컴파일 클래스패스가 필요 없다.
- **`com.tastyhouse.infrastructure` 한 줄이 jpa·mybatis·redis·벤더 모듈 전부를 덮는다** — 모든 infra 모듈 패키지가 `com.tastyhouse.infrastructure.{모듈}`로 통일돼 있기 때문이다(아래 [infrastructure 패키지 규칙](#infrastructure-패키지-규칙-루트--모듈명)).
- **web은 `apicommon.exception`을 스캔하지 않는다** — web-api는 자체 `GlobalExceptionHandler`를 가지므로, 공용 핸들러(`@RestControllerAdvice`라 스캔으로 바로 등록된다)가 web에 뜨지 않는 것은 조건이 아니라 **스캔 범위**가 보장한다.
- **순서 선언이 필요 없다**: 사용자 설정은 언제나 Boot auto-config보다 먼저 처리되므로 Redis `stringRedisTemplate`은 우리 것이 먼저 등록되고 Boot `RedisAutoConfiguration`의 `@ConditionalOnMissingBean`이 물러난다. 그래서 `RedisModuleConfig`·`JpaModuleConfig`에 `before`/`after` 같은 순서 지정이 없다. `RateLimitAspect`는 `apicommon.ratelimit`을 스캔하는 web·admin·ceo가 전부 Redis 카운터를 가지므로 빈 존재 조건 없이 등록하고, JWT 필터도 앱이 자체 필터 빈을 정의하지 않으므로 조건 없이 등록한다.

### 현재 규칙 — 새 라이브러리 모듈·패키지를 추가할 때 (imports 제거)

1. **빈은 이미 스캔되는 루트 아래에 둔다** — infra 모듈이면 `com.tastyhouse.infrastructure.{모듈}`(위 패키지 규칙), 그 밖에는 기존 스캔 루트(`security`·`logging`·`apicommon.ratelimit`·`apicommon.exception`·`apicommon.identifier`) 아래. 클래스패스에 올라오기만 하면 앱 `ModuleScanConfig`가 잡는다.
2. **`@EnableConfigurationProperties`가 필요하면 그 모듈 루트에 평범한 `{Xxx}ModuleConfig`를 둔다** — `@Configuration(proxyBeanMethods = false)`, 자기 패키지 `@ComponentScan` 없음(앱이 스캔한다). 등록할 것이 없으면 만들지 않는다.
3. **`AutoConfiguration.imports` 파일을 다시 만들지 않는다.** 가드: 4앱 `ApplicationLayerScanConfigTest`의 `ApplicationLayerScanAssertions#assertNoTastyhouseAutoConfiguration`(Boot `ImportCandidates`에 `com.tastyhouse.` 항목이 하나라도 있으면 실패).
4. **이 설정 클래스들에 `@ConditionalOnBean`/`@ConditionalOnMissingBean`을 쓰지 않는다** — auto-config가 아닌 일반 설정에서는 빈 정의 처리 순서에 결과가 좌우돼 조용히 빈이 빠지거나 남는다. 앱별 차이는 스캔 범위로, 환경별 차이는 `@ConditionalOnWebApplication`/`@ConditionalOnProperty`로 표현한다.
5. **새 최상위 패키지(`com.tastyhouse.{새 이름}`)를 스캔에 추가하려면** 그것을 써야 하는 각 앱의 `ModuleScanConfig` `basePackages`와 그 앱 `ApplicationLayerScanConfigTest`의 기대 목록(`assertScansModulesWithoutFilters`가 정확 일치를 검사한다)을 함께 고친다. 위 [import 순서 순위 표](code-style.md#자사-그룹-내부-계층-정렬-클린-아키텍처-원-안--밖)도 함께 갱신한다.

**앱은 `@Import`를 하나도 갖지 않는다.** 라이브러리 모듈은 `ModuleScanConfig`가, `application` 계층은 각 앱 부트스트랩의 static 중첩 `ApplicationLayerScanConfig`(`@ComponentScan(basePackages = "com.tastyhouse.application")`, 기본 필터·include 필터 없음)가 스캔한다. `application-core`는 앱 조립 지식을 갖지 않는다 — 무엇이 뜰지는 앱의 클래스패스(코어 + 자기 앱 모듈)가 정한다(아래 [앱 모듈 경계 규칙](#앱-모듈-경계-규칙-앱-마커-제거--앱-소속은-gradle-모듈이-표현한다)).

### 컨벤션 본문

- **클래스 명명 — `{Xxx}ModuleConfig`**: 등록할 것이 있는 라이브러리 모듈만 모듈 루트 패키지에 이 이름의 설정 클래스 1개를 둔다(`@Configuration(proxyBeanMethods = false)`). 자기 패키지 `@ComponentScan`을 갖지 않는다 — 스캔은 앱 `ModuleScanConfig`가 한다.
- **스캔 범위는 모듈 루트 패키지 단위다** — 다른 모듈의 패키지를 덮는 스캔과 그것을 되돌리는 `excludeFilters`를 두지 않는다(아래 [infrastructure 패키지 규칙](#infrastructure-패키지-규칙-루트--모듈명)).
  - **앱별로 켜고 끄는 빈만 조건부 `@Bean`으로 등록한다**: 스캔이 아니라 `@Bean` 메서드로 개별 등록해야 하는 대상은 "이 빈이 등록되는지 여부가 앱마다 갈린다"는 신호다. 지금 그런 대상은 `api-common-module`의 `ApiCommonRateLimitConfig#rateLimitAspect` 1개뿐이다(`@ConditionalOnWebApplication(SERVLET)` — 서블릿 웹 앱에서만 뜬다). 그 밖의 빈은 스캔으로 충분하다.
- **`@ConfigurationProperties`는 `@EnableConfigurationProperties`로 명시 등록한다**: `{Xxx}ModuleConfig`에 `@EnableConfigurationProperties(XxxProperties.class)`를 붙인다.
- **모듈 yml은 앱 `spring.config.import`로 로딩한다**: 자동 로딩은 `EnvironmentPostProcessor`가 있어야 가능한데 두지 않았고, `@PropertySource`로는 `logging.*`이나 `optional:configtree:` 같은 특수 프로퍼티 소스가 동작하지 않는다. 그래서 모듈을 앱에 붙이는 비용은 "gradle 1줄 + (설정이 있으면) yml import 1줄"이다.
- **별도 온오프 프로퍼티 스위치를 만들지 않는다**: 모듈을 끄려면 앱 `ModuleScanConfig` 목록이나 의존을 고친다(§"클래스패스 존재 = 활성화" 참고 — 프로퍼티 스위치를 새로 만들면 보안 회귀를 반복하기 쉽다).
- **`{Xxx}ModuleConfig`가 없는 모듈**: `application-core`·`{web,admin,ceo,batch}-application`(스캔은 앱 부트스트랩의 `ApplicationLayerScanConfig`가 한다) · `security-core`(타입 대부분이 빈이 아니다 — `JwtTokenProvider`는 앱별 하위 클래스가 `@Component`로 등록하고, 토큰 저장소 포트 3종은 인터페이스라 구현 어댑터가 `infrastructure:redis`에 있으며, `JwtProperties`만 `security-module`의 `@EnableConfigurationProperties`가 등록한다) · `domain`(프레임워크-프리라 Spring 자체를 모른다) · 조립 스타터 6개(`persistence`·`file-storage`·`oauth`·`pg`·`mail`·`sms` — 자바 코드가 없다) · `infrastructure:mysql`(yml만 있다) · `logging-module`·`infrastructure:restclient`·`aws-ses`·`aws-sns`·`javamail`(스캔만으로 충분하다) · `api-common-module`의 예외 핸들러(`GlobalExceptionHandler`가 스캔으로 직접 뜬다).

### "클래스패스 존재 = 활성화" 원칙

앱 `ModuleScanConfig`가 `com.tastyhouse.infrastructure`를 통째로 스캔하므로 **클래스패스에 올라온 infra 모듈은 전부 활성화**된다(batch에서 redis·OAuth 벤더가 안 잡히는 것은 클래스패스에 없어서다). **의존 선언(`implementation`/`runtimeOnly`) 자체가 활성화 신호**이고, 그 라이브러리를 앱이 실제로 쓰든 안 쓰든 클래스패스에 있으면 등록되며 `@Conditional*`(환경 조건)로만 발화 여부가 갈린다.

- **함의 — oauth 모듈 사례**: `infrastructure:oauth`를 실수로 `admin-api`의 `build.gradle`에 추가하면 벤더 4종이 admin에서도 스캔되고, 벤더 4종이 `@ConfigurationProperties`로 받는 web 전용 설정값이 비어 있어 기동이 실패한다 — 해석하지 못한 placeholder가 문자열 그대로 바인딩되는 것을 각 벤더 record의 compact constructor가 검사해 `IllegalStateException`으로 기동을 멈춘다(`infrastructure/oauth/AGENTS.md`). "의존을 추가했지만 아직 안 쓴다"는 상태는 안전하지 않다.
- **각 모듈은 전이로 끌려온 앱에서 등록돼도 안전한지 스스로 답해야 한다.** batch로의 재유입 방어선은 두 겹이다 — 먼저 **batch `ModuleScanConfig`가 `apicommon`·`security`를 스캔하지 않고**, 그다음 `ApiCommonRateLimitConfig`의 `@ConditionalOnWebApplication(SERVLET)`이 non-servlet 환경에서 발화를 거른다. 지금 batch 클래스패스에는 잠재울 대상이 없지만 조건을 지우지 않는 이유가 여기 있다.
- **새 라이브러리 모듈을 만들 때 스스로에게 물을 질문**: "이 모듈이 어느 앱에도 의도치 않게 전이로 끌려갈 수 있는가? 끌려간다면 그 앱에서 안전하게 비활성화되는 조건이 있는가?" 답이 "없다"면 조건을 추가하거나, 그 모듈이 전이 경로에 놓이지 않도록 의존 그래프를 재검토한다.

### 모듈별 설정 클래스 인벤토리

**모두 `@Configuration(proxyBeanMethods = false)`, 자기 패키지 `@ComponentScan` 없음 — 스캔은 앱 `ModuleScanConfig`.**

| 모듈 | 설정 클래스 | 하는 일 | 조건 |
|---|---|---|---|
| `infrastructure:jpa` | `JpaModuleConfig` | 빈 발견은 앱의 `com.tastyhouse.infrastructure` 스캔. `JpaModuleConfig`는 `@EnableJpaRepositories`/`@EntityScan`(`basePackageClasses` 자기 자신)·`@EnableJpaAuditing`·`@EnableTransactionManagement`만 갖는다 | — |
| `infrastructure:mybatis` | `MyBatisModuleConfig` | `@MapperScan(basePackageClasses = MyBatisModuleConfig.class, annotationClass = Mapper.class)` — MyBatis 기본 매퍼 스캔은 앱 패키지만 보므로 필수 | 없음(어댑터는 조건 없이 스캔되고, 같은 포트의 주입 대상은 JPA 어댑터의 `@Primary`가 고른다 — [영속 포트 기술 중립 규칙](ports-cqrs.md#영속-포트-기술-중립-규칙-포트는-jpamybatis-어느-쪽으로도-구현될-수-있어야-한다)) |
| `infrastructure:redis` | `RedisModuleConfig` | `@EnableConfigurationProperties(RedisTokenStoreProperties)` | 없음(순서 지정 없음 — 사용자 설정이 언제나 먼저 처리된다) |
| `security-module` | `SecurityModuleConfig` | `@EnableConfigurationProperties(JwtProperties)` + `@Bean JwtAuthenticationFilter`(POJO라 스캔 대상이 아니다) | `@ConditionalOnWebApplication(SERVLET)` |
| `logging-module` | 없음 | — | — |
| `api-common-module`(예외) | 없음 | `GlobalExceptionHandler`(`@RestControllerAdvice`)를 admin·ceo가 `apicommon.exception` 스캔으로 직접 등록. 빈 이름 `globalExceptionHandler` | 조건 없음 — web은 그 패키지를 스캔하지 않는다 |
| `api-common-module`(rate limit) | `ApiCommonRateLimitConfig` | `@Bean RateLimitAspect` | `@ConditionalOnWebApplication(SERVLET)` |
| `api-common-module`(ID 검사) | `ApiCommonIdentifierConfig` | `WebMvcConfigurer`로 `PositiveIdInterceptor` 등록(경로·요청 파라미터의 0 이하 ID를 400으로 거절) | `@ConditionalOnWebApplication(SERVLET)` |
| `infrastructure:restclient` · `aws-ses` · `aws-sns` · `javamail` | 없음 | — | — |
| `infrastructure:firebase` · `aws-s3` · `kakao-oauth` · `naver-oauth` · `apple-oauth` · `facebook-oauth` · `tosspayments` · `solapi` · `bbq` · `admdongkor` | `FirebaseModuleConfig` · `AwsS3ModuleConfig` · `KakaoOAuthModuleConfig` · `NaverOAuthModuleConfig` · `AppleOAuthModuleConfig` · `FacebookOAuthModuleConfig` · `TossPaymentsModuleConfig` · `SolapiModuleConfig` · `BbqModuleConfig` · `AdmdongkorModuleConfig` | 각자의 `@EnableConfigurationProperties`만 | 없음(벤더 클래스의 `@ConditionalOnProperty`는 스캔된 클래스에 있다) |
| `infrastructure:mysql`, 조립 스타터 6개 (`persistence`·`file-storage`·`oauth`·`pg`·`mail`·`sms`) | 없음 | 자바 코드가 없다 | — |

### 앱별 runtimeClasspath 감사표 (§4 — 어떤 auto-config가 어느 앱에서 발화하는가)

**어느 모듈의 빈이 어느 앱에 뜨는가**는 두 단계로 판정한다 — (1) 그 모듈이 앱 runtimeClasspath에 있는가, (2) 그 패키지를 앱 `ModuleScanConfig`가 스캔하는가. 제목의 "auto-config 발화"는 이 두 단계를 통과해 등록된다는 뜻이다.

`infrastructure:redis`는 **web·admin·ceo만 `runtimeOnly project(':infrastructure:redis')`로 직접 선언**해 받는다. `security-core`의 토큰 저장소 3종은 포트이고 구현이 `infrastructure:redis`에 있으므로 `security-core → infrastructure:redis` 간선이 없고, 그래서 `application-core`와 `batch-module`의 runtimeClasspath에는 `infrastructure:redis`·`api-common-module`·springdoc이 **없다**.

```bash
./gradlew :application-core:dependencies  --configuration runtimeClasspath | grep -c 'infrastructure:redis\|project :api-common-module'   # 0
./gradlew :batch-module:dependencies --configuration runtimeClasspath | grep -c 'infrastructure:redis\|project :api-common-module\|springdoc'  # 0
```

> `grep -c 'api-common'`처럼 느슨하게 세면 Firebase가 끌고 오는 **`com.google.api:api-common`**(무관한 서드파티)이 batch에서 7건 잡힌다. 우리 모듈은 `project :api-common-module`로 표기되므로 그렇게 좁혀서 센다.

| 모듈 | web | admin/ceo | batch | 등록 방식·조건 | 비고 |
|---|---|---|---|---|---|
| jpa(persistence 경유) | ● | ● | ● | `infrastructure` 스캔 | 의도 |
| Redis | ● | ● | **—** | `infrastructure` 스캔 | batch는 클래스패스에 없다. 토큰 저장소 어댑터 3종(`Redis{RefreshToken,Blacklist,SocialTempToken}Repository`)도 이 모듈에 있다 |
| ApiCommon(예외 핸들러) | 스캔 안 함 | ● 스캔(`apicommon.exception`) | 스캔 안 함 | 조건 없음 | web은 자체 핸들러를 쓴다 |
| ApiCommonRateLimit | ● 스캔 | ● 스캔 | 스캔 안 함 | `@ConditionalOnWebApplication(SERVLET)` | 포트 소유 `security-core`, 구현 `infrastructure:redis` |
| ApiCommonIdentifier | ● 스캔 | ● 스캔 | 스캔 안 함 | `@ConditionalOnWebApplication(SERVLET)` | batch는 HTTP 요청을 받지 않는다 |
| Security | ● | ● | — | `security` 스캔 + `@ConditionalOnWebApplication(SERVLET)` | batch는 jar도 없다 |
| Logging | ● | ● | ● | `logging` 스캔 | 의도 |
| restclient | ● | ● (admin) / — (ceo) | ● | `infrastructure` 스캔 | 앱이 직접 선언하지 않고 web은 oauth(경유 kakao/naver/apple/facebook-oauth)·pg(경유 tosspayments)·solapi, admin은 pg(경유 tosspayments), batch는 bbq·admdongkor·pg(경유 tosspayments)를 통해 전이로 실린다. ceo에는 없다(아래 [벤더 선택은 스타터 모듈이 한다](#벤더-선택은-앱이-아니라-스타터-모듈이-한다-챕터-03)) |
| Firebase | ● | ● | ● | `infrastructure` 스캔 | 앱이 아니라 `:infrastructure:file-storage`를 통해 전이로 실린다 |
| KakaoOAuth·NaverOAuth·AppleOAuth·FacebookOAuth·JavaMail·Solapi | ● | — | — | `infrastructure` 스캔 | 앱이 아니라 스타터 `:infrastructure:{oauth,mail,sms}`를 통해 web에만 전이로 실린다 |
| TossPayments | ● | ● (admin) / — (ceo) | ● | `infrastructure` 스캔 | 앱이 아니라 스타터 `:infrastructure:pg`를 통해 web(승인·취소·즉시 조회)·admin(관리자 주문 취소)·batch(주기 대사)에 전이로 실린다. 라우터는 코어에 있어 4앱 모두에 뜨지만 ceo에서는 빈 목록이다 |
| Bbq·Admdongkor | — | — | ● | `infrastructure` 스캔 | 의도 |
| AwsS3·AwsSes·AwsSns | — | — | — | — | jar 없음 |
| MyBatis | ● | ● (admin) / — (ceo) | — | `infrastructure` 스캔. 어댑터는 조건 없이 등록되고 주입은 JPA 쪽 `@Primary` | web-api·admin-api가 `runtimeOnly :infrastructure:mybatis` + `classpath:application-mybatis.yml` import — MyBatis 자동 설정·`@MapperScan`·XML 파싱이 web·admin에서만 일어난다(notice를 쓰는 앱이 둘이라서. ceo·batch에는 공지 기능이 없다) |

### 앱별 의존 (전환 후 — `runtimeOnly`로 하향)

| 앱 | `implementation` | `runtimeOnly` | 부트스트랩 중첩 설정 |
|---|---|---|---|
| web-api | `:application-core`, `:web-application`, `:security-module`, `:api-common-module` | `:infrastructure:persistence`, `:infrastructure:mybatis`, `:infrastructure:redis`, `:infrastructure:file-storage`, `:infrastructure:oauth`, `:infrastructure:pg`, `:infrastructure:mail`, `:infrastructure:sms`, `:logging-module` | `ApplicationLayerScanConfig` + `ModuleScanConfig` |
| admin-api / ceo-api | `:application-core`, `:admin-application` / `:ceo-application`, `:security-module`, `:api-common-module` | `:infrastructure:persistence`, `:infrastructure:redis`, `:infrastructure:file-storage`, `:logging-module` (+ admin만 `:infrastructure:mybatis`·`:infrastructure:pg`) | `ApplicationLayerScanConfig` + `ModuleScanConfig` |
| batch-module | `:application-core`, `:batch-application` | `:infrastructure:persistence`, `:infrastructure:file-storage`, `:infrastructure:bbq`, `:infrastructure:admdongkor`, `:infrastructure:pg`, `:logging-module` | `ApplicationLayerScanConfig` + `ModuleScanConfig` |

`:infrastructure:persistence`는 코드 없는 조립 모듈이라 `:infrastructure:jpa`와 `:infrastructure:mysql`을 `runtimeOnly`로 묶는다 — 앱은 jpa를 직접 선언하지 않고 전이로 받는다(`runtimeClasspath`에만 실린다). `runtimeOnly`를 유지하려고 `@Import`가 아니라 문자열 스캔을 쓴다.

앱의 `implementation`에는 `spring-boot-starter-data-redis`가 없다 — 앱 코드가 `StringRedisTemplate`을 직접 참조하지 않기 때문이다(토큰 저장소 키 접두사는 `security.token-store.key-prefix` 프로퍼티로 넘긴다. 아래 [함정 2](#후속-작업자가-밟기-쉬운-함정-2가지)).

`:infrastructure:restclient`·`:infrastructure:firebase`는 앱이 **직접 선언하지 않는다** — `:infrastructure:firebase`는 `:infrastructure:file-storage` 스타터가 `runtimeOnly`로 묶어 노출하므로 전이로 `runtimeClasspath`에만 실린다. `:infrastructure:restclient`는 벤더 모듈이 의존하는 HTTP 코어라 web(oauth 경유 — 스타터 `oauth`가 벤더 4종을 `runtimeOnly`로 조립하고 벤더가 코어를 의존한다 —·pg 경유 — `pg`가 `tosspayments`를 `runtimeOnly`로 조립하고 `tosspayments`가 코어를 의존한다 —·solapi 경유)·admin(pg 경유)·batch(bbq·admdongkor 경유, pg 경유)에만 전이로 실리고 **ceo의 `runtimeClasspath`에는 없다**(아래 [벤더 선택은 스타터 모듈이 한다](#벤더-선택은-앱이-아니라-스타터-모듈이-한다-챕터-03) 참고).

4앱의 `compileClasspath`에는 `infrastructure:*`·`logging-module`이 **없고**, `runtimeClasspath`에는 있다. api 모듈은 라이브러리 모듈의 어댑터 클래스를 컴파일 시점에 아예 볼 수 없다(헥사고날 경계가 의존 스코프로 강제된다).

### 벤더 선택은 앱이 아니라 스타터 모듈이 한다 (챕터 03)

**한 기능을 이루는 모듈 여러 개를 앱이 나열하지 않는다 — 조립 전용 스타터 모듈이 묶어서 노출하고, 앱은 그 스타터 하나만 의존한다.** 파일 저장의 `infrastructure:file-storage`가 그 형태다.

- **왜**: 스타터가 없으면 파일 저장을 쓰는 앱마다 벤더 구현(`:infrastructure:firebase`)을 `build.gradle`과 `spring.config.import`에 직접 나열하게 된다. 같은 벤더 결정이 4앱에 복제되고, 앱이 "Firebase로 저장한다"는 구현 선택을 알게 되어 헥사고날 경계와도 어긋난다.
- **형태**: `infrastructure:file-storage`가 벤더 구현(현재 firebase)을 `runtimeOnly`로 묶고 `application-file-storage.yml`이 `file.provider`와 벤더 yml의 중첩 `spring.config.import`를 소유한다. 앱은 `runtimeOnly project(':infrastructure:file-storage')` 1줄 + `classpath:application-file-storage.yml` 1줄만 갖는다. 앱은 **"파일을 저장한다"까지만 알고 "Firebase로"는 모른다** — `spring-boot-starter-data-redis`가 Lettuce를 고르는 것과 같은 형태다.
- **스타터는 코드가 없다**: 자바 소스도 설정 클래스도 갖지 않는다. 빈 등록은 조립 대상 벤더 모듈의 클래스가 앱 스캔으로 수행하고, 스타터는 "무엇을 조립하는가"만 선언한다. `compileJava`는 NO-SOURCE로 넘어가고 jar에는 yml만 실린다. 이 모듈에 코드를 넣으면 조립 선언과 구현이 섞여 존재 이유가 사라지므로, 벤더 무관 계약은 `application-core`가 소유한 포트 `FileStoragePort`(`com.tastyhouse.application.file.port.out`), 벤더 구현은 `infrastructure:{firebase,aws-s3}`로 보낸다.
- **전이 메커니즘**: `runtimeOnly`는 `runtimeElements` 변형에 포함되므로 스타터를 `runtimeOnly`로 의존하는 앱의 `runtimeClasspath`에 firebase가 전이로 실린다. **compileClasspath에는 없다** — 헥사고날 강제는 그대로다.
- **적용 판단 기준**: 여러 앱이 같은 조합(교체 가능한 벤더 구현과 그 설정)을 반복 선언하고 있으면 스타터 후보다. 반대로 앱마다 조합이 다르거나 벤더가 하나뿐이면 만들지 않는다 — 모듈만 늘고 얻는 것이 없다.
- **벤더가 도메인 포트를 직접 구현한다 (중간 SPI 없음)**: `FirebaseFileStorage`(`infrastructure:firebase`)·`S3FileStorage`(`infrastructure:aws-s3`)가 `implements FileStoragePort`이고, `@ConditionalOnProperty(file.provider)` 배타 선택이라 빈은 항상 하나다. 코어(`infrastructure:restclient`)에 별도 파일 저장 전략 인터페이스·위임 어댑터를 두지 않는다 — 시그니처가 도메인 포트와 같고 변환 없이 위임만 하는 계층은 다른 driven 어댑터(`MailSenderPort`·`SmsSenderPort`·`PgProviderGatewayPort`)와 형태만 어긋나게 만든다([결정 0021](../../infrastructure/file-storage/AGENTS.md#decision-0021)). 구현이 없으면 `infrastructure:jpa`의 `FileUrlResolver` 등 `FileStoragePort`를 주입받는 빈이 그 빈을 찾지 못해 기동이 실패한다(반증: `--file.provider=s3`로 admin-api를 aws-s3 모듈 없이 띄우면 `FileUrlResolver`에서 `APPLICATION FAILED TO START`). `infrastructure:firebase`는 코어를 의존하지 않고(domain-free — `:application-core`(포트 `FileStoragePort`)와 firebase-admin만), 코어는 `RestClient.Builder` customizer만 가진 HTTP 코어이며 예외·에러코드가 없다(외부 연동 실패 코드는 `WebErrorCode`·`BatchErrorCode` 소유 — 아래 "예외·에러코드 소유 규칙" 절). 상세는 `infrastructure/restclient/AGENTS.md`.
  - **조립 대상이 하나여도 스타터를 유지하는 이유**: 앱이 벤더 이름을 모른다는 목적은 조립 대상 개수와 무관하고, 벤더 전환이 스타터 두 파일(`build.gradle` 한 줄 + `application-file-storage.yml` 한 줄)로 끝난다. 위 적용 판단 기준의 "벤더가 하나뿐이면 만들지 않는다"는 **교체 가능한 벤더가 firebase·s3 둘**이므로 해당하지 않는다.

#### 공존형 채널 — PG 라우터 (`infrastructure:pg`)

파일 저장·메일·SMS는 벤더가 **배타적으로 하나만** 뜨는 `@ConditionalOnProperty` 스위치지만, 결제는 그렇지 않다. **여러 PG 벤더가 동시에 뜨고, 요청마다 `PgProvider` 키로 라우팅한다** — 한 채널에 벤더가 하나뿐이어도 나중에 벤더가 늘 때 배타 스위치가 아니라 **공존+라우팅**을 선택한 사례다.

- 벤더는 application SPI `PgProviderGatewayPort`를 구현한다(`infrastructure:tosspayments`의 `TossPaymentGatewayAdapter`, `provider()`가 application 전용 enum `PgProviderCode.TOSS` 반환). 소비 측이 실제로 호출하는 계약 `PgPaymentGatewayPort`는 domain `PgProvider`의 상수명(`String`)을 받으며, 벤더가 직접 구현하지 않고 **라우터 하나**만 구현한다 — 벤더가 늘어도 `PgPaymentGatewayPort` 구현 빈이 하나뿐이라 빈 모호성이 생기지 않는다.
- 라우터 `application-core`의 `application/payment/service/PgPaymentGatewayRouter`(package-private `@Service`)는 `List<PgProviderGatewayPort>`를 생성자로 받아 벤더의 `PgProviderCode`를 domain `PgProvider`로 변환(`name()` 일치, `application/.../architecture/EnumCodeConstantsTest`가 상수 일치를 검증)한 뒤 `supports(String)`로 골라 위임한다. 포트·라우터는 web(승인·취소·즉시 조회)·admin(관리자 주문 취소)·batch(주기 대사) 세 앱이 쓰므로 코어에 있고, 그래서 라우터 빈은 4앱 모두에 뜬다 — 벤더 어댑터는 `infrastructure:pg`를 조립한 web·admin·batch에만 있으므로 ceo에서는 빈 목록으로 생성된다([결정 0061](../../../docs/domain/payment.md#decision-0061)). 채널 모듈 `infrastructure:pg`는 `runtimeOnly project(':infrastructure:tosspayments')` 한 줄만 가진 코드 없는 조립 스타터다(`file-storage`·`oauth`와 같은 형태).
- **벤더 추가 = 두 줄, 항상 쌍으로**: `infrastructure:pg/build.gradle`에 `runtimeOnly project(':infrastructure:{새벤더}')` 한 줄과 `application-pg.yml`에 `classpath:application-{새벤더}.yml` import 한 줄. 한쪽만 추가하면 빈 등록은 됐는데 설정이 없어 `ConfigDataResourceNotFoundException`으로 기동이 실패하거나, 설정은 있는데 벤더 빈이 없어 라우팅 시점에 `ApplicationErrorCode.PG_PROVIDER_UNSUPPORTED`가 난다.

#### 공존형 채널 — 소셜 로그인 스타터 (`infrastructure:oauth`)

소셜 로그인도 제공자 4종(카카오·네이버·애플·페이스북)이 **동시에 떠야 하는 공존형**이다. `web-application`의 `auth/service/SocialOAuthClientRouter`(package-private `@Component`)가 `List<SocialOAuthClientPort>`를 `SocialProvider` 키 Map으로 묶고(중복 등록·`SocialProvider.values()` 누락은 생성 시 `IllegalStateException` — 기동 실패), 서비스 1개 `SocialLoginService`가 `resolve(provider)`로 벤더를 고른다. PG와 달리 라우터는 포트를 구현하지 않는다 — 소비처가 `auth.service` 하나뿐이라 라우팅 포트를 따로 두지 않는다([결정 0050](../../infrastructure/oauth/AGENTS.md#decision-0050)). 채널 모듈 `infrastructure:oauth`는 `file-storage`처럼 **자바 코드가 없는 스타터**다.

- 벤더 `infrastructure:{kakao,naver,apple,facebook}-oauth`가 각자 `{Vendor}OAuthModuleConfig`(`@EnableConfigurationProperties`만 — 빈 스캔은 web-api `ModuleScanConfig`의 `com.tastyhouse.infrastructure`)과 `application-{vendor}-oauth.yml`(`oauth.{vendor}.*`)을 소유한다. 스타터의 `application-oauth.yml`은 벤더 yml 4개를 중첩 import할 뿐이고, web-api `application.yml`에는 `classpath:application-oauth.yml` 한 줄만 있다.
- **`oauth.provider` 같은 배타 선택 키가 없다** — 벤더에 `@ConditionalOnProperty`를 붙여 하나만 뜨게 하면 라우터 생성 시 완전성 검사가 `IllegalStateException`으로 기동을 실패시킨다. 4종은 항상 함께 조립한다.
- **벤더 추가 = 두 줄, 항상 쌍으로**: `infrastructure/oauth/build.gradle`의 `runtimeOnly` 한 줄과 `application-oauth.yml`의 import 한 줄. 한쪽만 추가하면 `ConfigDataResourceNotFoundException`으로 기동이 실패하거나 벤더가 빈 설정으로 뜬다. 여기에 더해 web-api ArchUnit `LayerRulesTest#shouldDependOnOauthSpiOnlyNotProviderPackages`의 패키지 목록에도 새 패키지를 추가한다.
- **환경변수 누락은 기동 시점에 실패한다** — `@ConfigurationProperties`는 해석하지 못한 placeholder를 문자열 그대로 바인딩하므로, 벤더 record 4개가 compact constructor에서 null·공백·`${`를 검사해 `IllegalStateException`을 던진다. `@Validated` + `@NotBlank`로는 대체할 수 없다 — `${...}` 리터럴은 공백이 아니다. 상세는 `infrastructure/oauth/AGENTS.md`.

### 후속 작업자가 밟기 쉬운 함정 2가지

- **함정 1 — Boot 표준 빈과 이름이 겹치는 설정은 실제 기동으로 검증한다**: 우리 `RedisConfig`의 `stringRedisTemplate`은 Boot `RedisAutoConfiguration`의 동명 빈과 이름이 겹친다. 지금은 사용자 설정이 auto-config보다 먼저 처리되어 Boot 쪽 `@ConditionalOnMissingBean`이 물러나므로 문제가 없지만, 등록 순서가 바뀌면 `allow-bean-definition-overriding=false`(기본값)에서 4개 앱 전부 기동이 실패한다. Boot 표준 빈과 이름이 겹치는 빈을 새로 만들 때는 순서를 가정하지 말고 반드시 실제 기동으로 확인한다.
- **함정 2 — 앱이 라이브러리 타입을 직접 참조하면 `runtimeOnly`가 깨진다**: 앱 `@Configuration`이 `StringRedisTemplate` 같은 라이브러리 타입을 직접 참조하면, 그 라이브러리를 `runtimeOnly`로 둔 앱은 컴파일이 깨지고 서드파티 의존을 앱에 명시 선언하고 싶어진다. 그러지 말고 라이브러리가 파라미터를 프로퍼티로 받게 바꾼다 — 토큰 저장소의 앱별 키 접두사가 `security.token-store.key-prefix` 프로퍼티인 것이 그 사례다.
  - **일반화된 원칙은 [컴포지션 루트 규칙 §앱이 가질 수 있는 조립 코드의 상한](#앱이-가질-수-있는-조립-코드의-상한)에 있다.** 요지는 "앱이 라이브러리 타입을 직접 참조해야 하면 서드파티 의존을 앱에 추가하기 전에 라이브러리 쪽 흡수를 먼저 검토한다"이다.

## 패키지 최상위 지도

| 최상위 패키지 | 소유 모듈 | 계층 |
|---|---|---|
| `com.tastyhouse.domain..` | `domain` | 도메인 |
| `com.tastyhouse.application..` | `application-core` + `{web,admin,ceo,batch}-application` 5모듈 split package — 유스케이스(`<ctx>/port/in`·`<ctx>/service`) + 읽기 계약(`<ctx>/port/out`) + 도메인 이벤트 리스너(`<ctx>/listener`) 전부 | 패키지만으로는 어느 앱 소속인지 알 수 없다 — 앱 소속은 그 클래스가 들어 있는 Gradle 모듈(코어 `application-core` / `{web,admin,ceo,batch}-application`)이 표현한다(`security-core`/`security-module` 선례와 같은 split package. 아래 [앱 모듈 경계 규칙](#앱-모듈-경계-규칙-앱-마커-제거--앱-소속은-gradle-모듈이-표현한다)). 읽기 계약 소유 판정은 [소유 규칙](ports-cqrs.md#query-daoqueryportresult-dtosearchcondition-소유-규칙-읽기-계약은-전부-application-core가-소유-구현은-infrastructurejpa) 참고 |
| `com.tastyhouse.webapi..` | `web-api` | 인바운드 어댑터 |
| `com.tastyhouse.adminapi..` | `admin-api` | 인바운드 어댑터 |
| `com.tastyhouse.ceoapi..` | `ceo-api` | 인바운드 어댑터 |
| `com.tastyhouse.batch..` | `batch-module` | 인바운드 어댑터(트리거) |
| `com.tastyhouse.infrastructure.jpa..` | `infrastructure:jpa` | 아웃바운드 어댑터(DB — JPA·QueryDSL). `infrastructure:persistence`는 코드 없는 조립 모듈이라 패키지가 없다 |
| `com.tastyhouse.infrastructure.redis..` | `infrastructure:redis` | 아웃바운드 어댑터(Redis) |
| `com.tastyhouse.infrastructure.restclient..` | `infrastructure:restclient`(코어) | 아웃바운드 어댑터(외부 연동 코어). 하위 패키지가 없고, 예외·에러코드도 없다 |
| `com.tastyhouse.infrastructure.{벤더}..` | **벤더 13모듈이 모듈마다 루트 하나씩** — `:firebase`(`.firebase`) / `:aws-s3`(`.aws.s3`) / `:aws-ses`(`.aws.ses`) / `:aws-sns`(`.aws.sns`) / `:kakao-oauth`(`.kakao.oauth`) / `:naver-oauth`(`.naver.oauth`) / `:apple-oauth`(`.apple.oauth`) / `:facebook-oauth`(`.facebook.oauth`) / `:tosspayments`(`.tosspayments`) / `:javamail`(`.javamail`) / `:solapi`(`.solapi`) / `:bbq`(`.bbq`) / `:admdongkor`(`.admdongkor`). 코드 없는 스타터 `:file-storage`·`:oauth`·`:pg`·`:mail`·`:sms`는 패키지가 없다 | 아웃바운드 어댑터(외부) — 규칙은 아래 [infrastructure 패키지 규칙](#infrastructure-패키지-규칙-루트--모듈명). 모듈마다 루트가 겹치지 않으므로 split package가 아니다 |
| `com.tastyhouse.security..` | **2개 모듈이 나눠 소유** — `security-core`(서블릿-프리: `JwtTokenProvider`·토큰 저장소 포트) / `security-module`(서블릿 결합: 인증 필터·EntryPoint·AccessDeniedHandler) | 공유(보안) — split package(모듈명과 패키지명이 어긋나는 사례 — infrastructure 모듈은 이 형태를 쓰지 않는다) |
| `com.tastyhouse.apicommon..` | `api-common-module` | 공유(HTTP 플럼빙) |
| `com.tastyhouse.logging..` | `logging-module` | 공유(횡단) |

## infrastructure 패키지 규칙 (루트 = 모듈명)

**`backend/infrastructure/` 아래 모듈의 자바 루트 패키지는 `com.tastyhouse.infrastructure.{Gradle 모듈명의 하이픈을 점으로}` 하나다.** 모듈 하나가 루트 하나를 갖고, 두 모듈의 루트가 겹치지 않는다.

**왜 한 규칙인가**: 앱 `ModuleScanConfig`의 `com.tastyhouse.infrastructure` 한 줄이 모든 infra 모듈을 덮고, 어느 모듈의 스캔도 다른 모듈을 침범하지 않는다. 또 `DomainPurityTest`·application `LayerRulesTest`가 금지하는 `com.tastyhouse.infrastructure..`가 벤더·restclient까지 빈틈없이 덮는다 — 루트가 모듈마다 제각각이면 이 금지에 구멍이 생긴다([결정 0037](../../AGENTS.md#decision-0037)). FQN 문자열은 JPQL·yml·logback·AOP pointcut·Redis 직렬화 어디에도 없으므로 패키지 이동이 런타임 동작을 바꾸지 않는다.

- **모듈명 → 패키지**: 하이픈을 점으로 바꾼다. `jpa`→`.jpa`, `redis`→`.redis`, `restclient`→`.restclient`, `kakao-oauth`→`.kakao.oauth`, `aws-s3`→`.aws.s3`, `admdongkor`→`.admdongkor`. 새 모듈도 같은 규칙으로 정한다.
- **코드 없는 조립 스타터(`persistence`·`file-storage`·`oauth`·`pg`·`mail`·`sms`)는 패키지를 갖지 않는다.** 이름은 예약된 것으로 보지만, jpa의 인증 컨텍스트는 `com.tastyhouse.infrastructure.jpa.{emailverification,phoneverification}`라 충돌하지 않는다. `com.tastyhouse.infrastructure.persistence` 패키지는 존재하지 않는다.
- **`{Xxx}ModuleConfig`(필요할 때만)는 루트 패키지에 두고, `@ComponentScan`을 갖지 않는다** — 스캔은 앱 `ModuleScanConfig`의 `com.tastyhouse.infrastructure` 한 줄이 맡는다(위 [모듈 등록 컨벤션](#모듈-등록-컨벤션-auto-configuration--챕터-02)). 다른 모듈을 덮는 스캔과 그것을 되돌리는 `excludeFilters`를 두지 않는다.
- **하위 패키지는 허용 목록 안에서만 만든다.**
  - 벤더: 외부 API의 요청·응답 wire DTO도 `{루트}`에 평면으로 두고 package-private으로 선언한다. package-private 타입은 같은 패키지에서만 보이므로, 그 DTO를 쓰는 `*Client`와 같은 패키지에 있어야 하기 때문이다(아래 [접근 제어자 규칙](code-style.md#접근-제어자-규칙-내부-구현은-package-private)). Client·Adapter·Properties·Config도 루트에 평면으로 둔다. 결과적으로 **벤더 모듈에는 하위 패키지가 없다.**
  - jpa: `{루트}.{컨텍스트}[.{하위 컨텍스트}].{persistence|query}` + `{루트}.config` + `{루트}.shared.{persistence|query|event}`. 쓰기(`persistence`)·조회(`query`) 이원 구조다.
  - redis: 기능 하위 패키지(`ratelimit`·`token`)를 쓴다.
  - mybatis: `{루트}.{컨텍스트}.{persistence|query}` — 지금은 `notice` 하나이고 쓰기(`notice.persistence`)와 조회(`notice.query`)가 함께 있어 jpa 모듈처럼 나눴다. 두 패키지의 경계는 mybatis `LayerRulesTest`의 `queryShouldNotDependOnDomain`·`persistenceShouldNotDependOnQuery`가 지킨다. 매퍼 XML은 `src/main/resources/mapper/{컨텍스트}/`에 둔다. + 루트의 `MyBatisModuleConfig`.
- **가드**: 각 모듈 아키텍처 테스트의 `shouldResideInModuleRootPackage`가 `build/classes/java/main`의 모든 클래스가 자기 루트 아래 있는지 검사한다 — 벤더 13개는 `VendorLayerRulesTest`, jpa는 `LayerRulesTest`, redis·restclient·mybatis는 `architecture/PackageRootTest`(이 셋은 이 가드 때문에 `testImplementation 'com.tngtech.archunit:archunit-junit5:1.2.1'`을 갖는다). 같은 테스트 클래스의 `topLevelClassesShouldNotBePublic`이 최상위 클래스의 `public`을 금지해, wire DTO를 다시 `public`·`dto` 하위 패키지로 되돌리면 빌드가 실패한다([접근 제어자 규칙](code-style.md#접근-제어자-규칙-내부-구현은-package-private)).
- **ArchUnit 패키지 술어는 루트를 끝까지 적는다**: jpa `LayerRulesTest`는 `"com.tastyhouse.infrastructure.jpa..persistence.."`·`"com.tastyhouse.infrastructure.jpa..query.."`, 앱 4개 `LayerRulesTest#shouldNotDependOnInfrastructurePersistence`(메서드명 유지)는 `"com.tastyhouse.infrastructure.jpa.."`, mybatis `LayerRulesTest`의 금지 패키지도 `"com.tastyhouse.infrastructure.jpa.."`다. `infrastructure..persistence..`로 줄이면 다른 영속 기술 모듈의 패키지까지 대상에 들어올 수 있다.

## 앱 모듈 경계 규칙 (앱 마커 제거 — 앱 소속은 Gradle 모듈이 표현한다)

**"이 클래스는 어느 앱 것인가"를 애노테이션이 아니라 Gradle 모듈이 표현한다.** 앱 소속 마커 애노테이션을 쓰지 않는다 — 마커는 **컴파일러가 모르는 약속**이라 잘못 달거나 빠뜨려도 빌드가 통과하고, 그 구멍을 ArchUnit 규칙 여러 개로 메워야 한다. 모듈 경계에서는 다른 앱의 타입을 쓰면 **컴파일이 실패**하므로 규칙이 아니라 컴파일러가 지킨다([결정 0036](../../AGENTS.md#decision-0036)).

### 무엇이 어디에 사는가

| 모듈 | 담는 것 | 의존 |
|---|---|---|
| `application-core`(코어) | **2개 앱 이상이 쓰는 것** — 공유 도메인 서비스, 도메인 이벤트 리스너 13종(`<ctx>/listener`), `shared/**`(`SharedBeanConfig` 포함), **모든 `port.out` 계약**(읽기 계약·write 포트·Command 반환 Result), web·admin·batch가 함께 쓰는 PG SPI `payment.port.out.{PgProviderGatewayPort,PgPaymentGatewayPort,PgCancelResult,PgCancelFailure,PgCancelLookupResult,PgCancelLookupStatus,PgProviderCode,PgConfirmResult,PgConfirmFailure,PgPaymentLookupResult,PgPaymentLookupStatus,TossPaymentDetail}`와 라우터 `payment/service/PgPaymentGatewayRouter` | 앱 모듈을 모른다 |
| `web-application` | web 전용 `@Service`/`@Component`·UseCase(`port.in`)·Command record·web 전용 도메인 서비스 + **web 전용 SPI 포트**: `emailverification.port.out.{MailSenderPort,MailSendResult}`, `phoneverification.port.out.{SmsSenderPort,SmsSendResult,SmsSendFailure}`, `auth.port.out.{SocialOAuthClientPort,SocialAuthorization,SocialCredential,SocialOAuthResult,SocialOAuthFailure,SocialProfile,SocialProvider}` | `api project(':application-core')` |
| `admin-application` | admin 전용 빈·UseCase·Command·도메인 서비스 | `api project(':application-core')` |
| `ceo-application` | ceo 전용 빈·UseCase·Command·도메인 서비스 + **ceo 전용 SPI 포트**: `ceo.port.out.ReplyPhraseTextValidatorPort`(구현 `shop/service/ReplyPhraseProhibitedWordValidatorAdapter`와 유일한 소비자가 ceo다) | `api project(':application-core')` |
| `batch-application` | batch 전용 빈·UseCase·Command·도메인 서비스 + **batch 전용 SPI 포트**: `crawling.bbq.port.out.*`(`BbqMenuPort`·`RemoteImagePort`·DTO), `region.port.out.{AdminDongBoundaryPort,AdminDongBoundaryFetchResult,AdminDongBoundarySource,BoundaryCoordinate,BoundaryRing}` | `api project(':application-core')` |

- **자바 패키지는 5모듈 공통이다** — 5모듈 모두 `com.tastyhouse.application.<ctx>..`를 쓴다(split package). 클래스를 모듈 사이로 옮겨도 import가 바뀌지 않아 이동 비용이 작다. 선례는 `security-core`/`security-module`(`com.tastyhouse.security..`)이다.
- **앱 모듈은 평면 이름(`web-application` 등)이고 `java-library`다.** `api project(':application-core')`이므로 앱 모듈을 의존하면 코어도 함께 보인다.
- **앱 전용 SPI 포트가 앱 모듈에 있는 이유**: 그 포트의 구현(벤더)이 그 앱에만 조립되기 때문이다. 예컨대 `MailSenderPort`가 코어에 있으면 admin·ceo·batch의 코어 빈이 그것을 주입받아도 컴파일이 통과하고 기동 시점에야 빈이 없다고 실패한다. 앱 모듈에 두면 **코어가 `MailSenderPort`를 import하는 순간 컴파일 에러**다.

### `<ctx>/port/out`에 사는 것

- **`<ctx>/port/out`은 "이 도메인의 모든 아웃바운드 계약"이다** — 읽기 계약(QueryPort·Result·SearchCondition) + 아웃바운드 SPI(`SocialOAuthClientPort`·`BbqMenuPort`·`RemoteImagePort`·`AdminDongBoundaryPort`) + **커맨드 서비스가 반환하는 Result/View record**가 함께 산다.
- **`port.out`의 interface는 이름이 `Port`로 끝난다 (예외 0개)** — `SmsSenderPort`·`MailSenderPort`·`SocialOAuthClientPort`·`PgProviderGatewayPort`·`PgPaymentGatewayPort`(application-core)·`ReplyPhraseTextValidatorPort`(ceo-application) 등. 구현 클래스(`SolapiSmsClient`·`KakaoOAuthClient`·`PgPaymentGatewayRouter` 등)와 함께 사는 `*Result`·`*Failure`·`PgProviderCode`는 포트가 아니므로 이 접미어를 붙이지 않는다. 가드는 코어 `application-core`의 `OutboundPortNamingRulesTest`(4개 앱 application 모듈을 testImplementation으로 import하므로 앱 모듈 포트까지 검사)다.
  - **그래서 `commandServicesShouldNotDependOnQueryPorts`는 이름 기준이다**: `port.out`에 Command 반환 record가 함께 살므로, 이 규칙이 패키지 술어(`resideInAPackage("..port.out..")`)라면 그 record를 반환하는 커맨드 서비스가 정당한 반환 타입인데도 위반으로 잡힌다. 그래서 판별을 **이름 기준**(`haveSimpleNameEndingWith("QueryPort")` / `"QueryService"`)으로 한다. 같은 이유로 api 3모듈의 `controllersShouldNotDependOnQueryPorts`도 이름 기준이다.

### 실행 앱·벤더의 의존

| 의존하는 모듈 | application 계층 의존 |
|---|---|
| `web-api` / `admin-api` / `ceo-api` / `batch-module` | `implementation project(':application-core')` + `implementation project(':{web,admin,ceo,batch}-application')` |
| `infrastructure:{kakao,naver,apple,facebook}-oauth`, `javamail`, `solapi`, `aws-ses`, `aws-sns` | `:web-application`(구현하는 SPI 포트가 그 모듈에 있다) |
| `infrastructure:{bbq,admdongkor}` | `:batch-application` |
| `infrastructure:jpa`, `infrastructure:mybatis`, `firebase`, `aws-s3`, `tosspayments`, `security-module`, `api-common-module` | `:application-core`만 (`tosspayments`가 구현하는 PG SPI는 web·admin·batch가 함께 쓰므로 코어에 있다) |

### 앱 모듈을 나눠도 컴파일 게이트가 동작하는 이유

`infrastructure:jpa`가 application에서 import하는 것은 `..port.out..`뿐이고 `port.out`은 앱 전용 SPI 포트를 빼면 전부 코어에 있으므로, **jpa는 코어 하나만 의존**한다. 따라서 앱 모듈끼리는 어떤 경로로도 서로를 보지 못하고, 컴파일 게이트가 진짜로 동작한다. 영속 어댑터가 앱 모듈을 의존하게 되면(예: 앱 모듈에 읽기 계약을 두면) 영속 모듈을 거쳐 앱 모듈이 서로를 보게 되어 이 게이트가 사라지므로, 읽기 계약은 앱 모듈에 두지 않는다.

### 스캔 설정

각 앱 부트스트랩(`WebApiApplication`·`AdminApiApplication`·`CeoApiApplication`·`BatchApplication`)의 static 중첩 클래스 `ApplicationLayerScanConfig`가 스캔을 소유한다 — `@Configuration(proxyBeanMethods = false) @ComponentScan(basePackages = "com.tastyhouse.application")`, 기본 필터, include 필터 없음.

- **무엇이 뜨는가는 앱의 클래스패스(코어 + 자기 앱 모듈)가 정한다** — "클래스패스 존재 = 활성화". `@Service`가 없으면 뜨지 않는다(일반 Spring과 같다).
- **중첩 클래스여야 하는 이유(Spring 6.1 함정)**: Spring Framework 6.1.5 `ConfigurationClassParser`는 설정 클래스에 **직접 붙은** `@ComponentScan`을 먼저 모으고, 하나라도 있으면 메타 애노테이션(`@SpringBootApplication` 안의 `@ComponentScan`)은 **무시한다**. 그래서 `@SpringBootApplication` 클래스에 `@ComponentScan`을 직접 달면 앱 자기 패키지 스캔과 Boot의 `TypeExcludeFilter`·`AutoConfigurationExcludeFilter`가 **조용히 사라진다**(금지). static 중첩 `@Configuration`은 별도 설정 클래스로 처리되어 이 문제가 없다. 부작용으로 `com.tastyhouse.application` 클래스패스 스캔이 기동 시 2회 돈다(중첩 클래스 처리 경로 + 앱 기본 스캔이 모두 이 클래스를 발견; 두 번째는 `ClassPathBeanDefinitionScanner.isCompatible`로 건너뛰어 빈은 중복되지 않는다). 설정 클래스 자신의 빈 이름은 `webApiApplication.ApplicationLayerScanConfig`처럼 되지만 주입 대상이 아니다.
- **스캔 설정은 앱이 소유한다** — `application` 계층에 "어느 앱이 무엇을 싣는가"라는 조립 지식을 두지 않는다([컴포지션 루트 규칙](#앱이-가질-수-있는-조립-코드의-상한)). 가드: 각 앱 모듈의 `ApplicationLayerScanConfigTest`(단정 본문은 `application-core` testFixtures의 `ApplicationLayerScanAssertions` 한 곳에 있고 앱 테스트는 부트스트랩만 넘긴다)와 코어의 `LayerRulesTest#applicationShouldNotDeclareComponentScan`(앱 조립 config가 application에 생기는 것 차단). 상세는 각 모듈 `AGENTS.md`의 `## 봉인·가드 목록`.
- **함의 — 다른 앱 모듈을 실수로 의존에 추가하면 그 앱의 빈이 전부 뜬다.** 필터가 없으므로 클래스패스에 있는 것은 다 스캔된다. 이것을 막는 가드가 아래 `ApplicationModuleClasspathTest`다.

### 새 클래스를 추가할 때 (어느 모듈에 두나)

1. **그 클래스를 쓰는 앱이 하나면 그 앱의 `{앱}-application`에 둔다.** UseCase 인터페이스·Command record·유스케이스 서비스(`{도메인}{동작}Service`/`{도메인}{관점}QueryService`)는 언제나 앱 모듈이다(코어에는 UseCase가 0개다).
2. **2개 앱 이상이 쓰는 도메인 서비스만 코어 `application-core`에 둔다.** 처음엔 한 앱만 쓰다가 두 번째 앱이 필요해지면 그때 코어로 옮긴다(패키지가 같아 import는 안 바뀐다).
3. **빈이면 언제나 `@Service`(또는 `@Component`)를 단다.**
4. **리스너(`@TransactionalEventListener`)와 `@Configuration`은 코어에만 둔다.** 이벤트는 어느 앱이 발행하든 후속 처리가 빠지면 안 되기 때문이다. `@Configuration`이 스테레오타입 클래스를 `@Bean`으로 다시 등록하면 스캔과 겹치므로 금지한다.
5. **`port.out` 계약은 코어에 둔다.** 예외는 위 표의 앱 전용 SPI 포트뿐이다(구현이 그 앱에만 조립되는 포트).
6. **코어 빈은 앱 모듈에만 구현체가 있는 인터페이스를 주입받지 않는다**(아래 가드).

- **오케스트레이터와 도메인 서비스의 구분**: **`port.in` UseCase를 구현하면 오케스트레이터, 아니면 도메인 서비스**다. 둘 다 `@Service`를 단다.

### 가드

| 대상 | 가드 |
|---|---|
| 앱 간 수평 의존·앱 전용 포트 소비·Command 소속 | **컴파일 게이트**(다른 앱 모듈은 클래스패스에 없다) |
| 리스너·`@Configuration` 위치 | 코어 `LayerRulesTest#listenersAndConfigsShouldResideInCore`(리스너·`@Configuration`은 코어에만) |
| 코어에 UseCase가 새는 것 | `#coreShouldNotContainUseCasesOrOrchestrators` |
| 코어 빈이 앱에만 있는 구현을 주입 | `#coreBeansShouldOnlyDependOnCoreVisibleTypes` — 모든 `@Service`/`@Component` 빈(코어·앱 모듈 모두)의 생성자 파라미터 중 `com.tastyhouse.application.` 인터페이스마다 **후보** = 그 인터페이스의 추상이 아닌 스테레오타입 구현체(같은 인터페이스를 생성자로 받는 데코레이터는 제외) + 그 타입을 반환하는 `@Bean` 메서드. 후보가 1개 이상이면, 그 빈이 뜨는 **각 앱 컨텍스트**(코어 빈 → 4앱 전부, 앱 빈 → 자기 앱. 컨텍스트 = 코어 + 그 앱 모듈)에서 보이는 후보가 0개면 위반(구현이 다른 앱 모듈에만 있어 그 앱이 기동하지 못한다), 2개 이상이면 모호 위반이다. 위반은 Set으로 모아 한 번에 보고한다. anchor: 검사한 의존 ≥ 300, 후보가 1개 이상인 의존(`RESOLVED_FLOOR`) ≥ 43. **알려진 한계**: `@Primary`/`@Qualifier`는 모델링하지 않는다. infrastructure 구현체는 import 대상이 아니어서 후보 0인 의존(jpa·벤더가 구현하는 포트)은 건너뛴다 |
| `@Configuration`의 이중 등록 | `#configurationsShouldNotRegisterStereotypedClasses` |
| `commandRecordsShouldBeBoundaryTyped`의 batch 예외 | 클래스의 출처 모듈(`batch-application`)로 판정 |
| `BatchSchedulerRulesTest` 대상 | `batch-application` 출처 클래스 |
| 개수 anchor(`RuleAnchorTest`) | `#moduleBeanCounts`(web ≥83 · admin ≥65 · ceo ≥122 · batch ≥15 · core ≥47)·`#moduleUseCaseCounts`(web ≥179 · admin ≥207 · ceo ≥194 · batch =13 · core =0) |
| 스캔 형태(`ApplicationLayerScanConfigTest`) | `assertScansApplicationLayerWithoutFilters` — basePackages가 정확히 `com.tastyhouse.application`, `useDefaultFilters = true`, include/exclude 필터 없음 |
| 다른 앱 모듈의 클래스패스 유입 | 4앱 각 `ApplicationModuleClasspathTest` + `ApplicationLayerScanAssertions#assertLoadsOnlyOwnApplicationModule(ModuleOrigin.XXX)` — 앱 테스트 클래스패스의 `com.tastyhouse.application` 클래스(main 출력)를 ArchUnit으로 읽어 출처 모듈 집합이 **정확히 `{application-core, 자기 앱 모듈}`**인지 `ModuleOrigin`으로 판정한다. 테스트 전용 표식 리소스를 main 산출물에 싣지 않는다 |

- **출처 모듈 판정 — testFixtures `com.tastyhouse.architecture.ModuleOrigin`**: 규칙은 `ModuleOrigin.from(module)`(ArchUnit `DescribedPredicate`)로 "그 모듈의 main 출력에서 온 클래스"를 고른다. **main 출력만 인정한다** — 클래스 디렉터리 `.../{module}/build/classes/java/main/...`, main jar `{module}-<버전>.jar`. testFixtures 출력(`build/classes/java/testFixtures`, `*-test-fixtures.jar`), IntelliJ 자체 빌드 출력(`out/production/...`), 해석할 수 없는(opaque·형식이 깨진) URI는 전부 `IllegalStateException`이다(조용히 빈 집합이 되어 규칙이 공허 통과하지 않게). 그래서 **아키텍처 테스트는 Gradle로 실행해야 한다** — IntelliJ에서는 "Build and run using: Gradle" 설정이 필요하다. `ModuleOriginTest`가 짝 테스트다.
- **split package FQCN 중복 금지 — `SplitPackageUniquenessTest`**: 패키지가 같으므로 같은 FQCN이 core와 앱 모듈에 함께 생겨도 컴파일은 통과하고 클래스패스 순서로 한쪽이 조용히 가려진다. ArchUnit은 같은 이름을 하나로 합쳐 보므로, 5모듈의 소스 경로를 훑어 중복 상대 경로를 실패시킨다(근거 `backend/application-core/AGENTS.md`의 "앱 모듈 경계 가드").
- **아키텍처 테스트는 코어 `application-core`의 테스트에 둔다.** `:application-core`이 `testImplementation project(':{앱}-application')` 4줄을 가져 ArchUnit이 5모듈을 모두 본다(test → main 방향이라 Gradle 순환이 아니다).
- **공유 테스트 더블은 코어 testFixtures의 `com.tastyhouse.testsupport.<ctx>..`에 있다**(`Fake*`/`Stub*`/`Recording*`/`LogCapture` 20개). `RuleAnchorTest#testFixturesShouldNotResideInApplicationPackage`가 testFixtures에 `com.tastyhouse.application` 패키지를 금지하기 때문이다. import 순서에서 `testsupport`는 4순위다(아래 [코딩 스타일](code-style.md#코딩-스타일-import-순서)).
- **`ServiceContextBoundaryTest#domainServices()`의 대상 집합은 구조 조건 + 이름 목록이다.** 모든 서비스가 `@Service`를 달므로 스테레오타입 유무로는 도메인 서비스를 고를 수 없다. 그래서 **구조 조건**(`..service..`, 인터페이스 아님, `@Configuration` 아님, `port.in` 구현 아님)에서 **FQN 목록 `EXCLUDED_COLLABORATORS` 21개**를 뺀다 — 컨텍스트 경계 검사 대상이 아닌 협력 빈(Executor 6 · `SocialLoginService` 1 · Validator 7 · Reader 1(`ShopFoodTypeCategoryReader`) · `OwnedShopIdProvider` · `MemberAuthService` · `CredentialLoginService` · `PhoneLoginService` · `AuthPasswordResetService` · `AdminDongSyncRunner`)이다. 짝 테스트 `excludedCollaboratorsShouldNotBeStale`이 목록의 낡은 항목을 잡는다 — 단 **더 이상 존재하지 않거나 구조 조건에 맞지 않게 된 항목만** 잡고, "빼도 경계 규칙을 통과할 항목"은 잡지 못한다. `SEALED_VIOLATIONS`는 별도 봉인 목록이다. 새 협력 빈을 만들면 목록에 넣을지 판단해야 한다.
- 위 규칙은 전부 위반 probe로 실패를 확인했다(코어가 `MailSenderPort`를 import하면 컴파일 에러인 것도 확인).

## 앱 마커 규칙 (챕터 03 — 스캔이 패키지에서 애노테이션으로)

폐기됨. 앱 소속은 마커 애노테이션이 아니라 Gradle 모듈이 표현한다 — 현재 규칙은 [앱 모듈 경계 규칙](#앱-모듈-경계-규칙-앱-마커-제거--앱-소속은-gradle-모듈이-표현한다). 경위는 [결정 0036](../../AGENTS.md#decision-0036).

## api 모듈 공용 플럼빙 소유 규칙 (`api-common-module`)

**web-api/admin-api/ceo-api에서 내용이 완전히 동일한(= package 선언 줄만 다른) 비도메인 플럼빙 타입은 모듈별로 복제하지 않고 `api-common-module`이 단독 소유합니다.** 모듈 독립성을 이유로 복제해 두어도, 파일이 한 글자도 다르지 않다면 복제가 보호하는 "소비자별 계약 차이"는 실재하지 않습니다. 계약이 같은 것을 복제해 두면 한쪽만 고쳐지는 드리프트가 생기므로, **동일함이 확인된 것만** 통합합니다.

- **모듈 형태**: `java-library` + `bootJar` 비활성 + `implementation` 의존. `security-module` 선례를 그대로 따릅니다(도메인 포트가 없는 공유 기술은 별도 공유 모듈이 소유).
- **통합 판정 기준 — "완전 동일"만**: `diff` 결과가 package 선언 1줄뿐인 것만 대상입니다. 한 줄이라도 **의미 있는** 차이가 있으면 그 차이가 소비자별 계약 차이인지 우연인지 먼저 판정하고, 계약 차이면 통합하지 않고 각 모듈에 남깁니다.
- **Swagger `@Schema` 문구 차이는 통합하지 않는 사유입니다**: `description`이 "가게" vs "내 가게"처럼 다르면 필드 구조가 같아도 **API 문서에 노출되는 값이 달라지므로** 통합 대상에서 제외합니다(그 문구가 소비자별로 의도된 설명이기 때문).

### 통합된 것 (`api-common-module` 소유)

| 타입 | 패키지 | 통합 근거 |
|---|---|---|
| `ApiResponse<T>` | `apicommon.common` | 3모듈 복제(diff 1줄) |
| `PaginationResponse<T>` | `apicommon.common` | 3모듈 복제(diff 1줄) |
| `PageRequest` | `apicommon.common` | 3모듈 복제(diff 1줄) |
| `GlobalExceptionHandler` | `apicommon.exception` | admin↔ceo 복제(diff 1줄) — **web-api는 제외** |
| `ProblemDetails` | `apicommon.exception` | web-api↔공용 핸들러의 `problemDetail(...)` private 헬퍼 복제(바이트 동일) — **web-api도 이것만은 공유** |

**핸들러 중복 방지는 스캔 범위입니다**: admin-api·ceo-api의 `ModuleScanConfig`만 `com.tastyhouse.apicommon.exception`을 스캔하고 web-api는 스캔하지 않습니다. `GlobalExceptionHandler`는 `@RestControllerAdvice`라 스캔으로 바로 등록되며 빈 이름은 기본값 `globalExceptionHandler`입니다(주입처 없음). web에 자체 핸들러와 공용 핸들러가 함께 뜨지 않는 것은 조건이 아니라 스캔 목록이 보장하고, 그 목록은 각 앱 `ApplicationLayerScanConfigTest`가 정확 일치로 검사합니다. `@ConditionalOnMissingBean`은 일반 `@Configuration`에서 처리 순서에 좌우돼 믿을 수 없어 쓰지 않습니다. `ProblemDetails`는 **`@Component`가 아닌 static 유틸**이라 빈 등록과 무관하며, web-api가 그대로 import해서 씁니다. ([결정 0038](../../AGENTS.md#decision-0038))

### 복제를 유지하는 것 (허용 목록 — 통합 금지)

아래는 이름이 같아도 **내용이 실제로 달라** 각 모듈이 각자 소유합니다. 통합하려는 시도가 반복되지 않도록 사유를 명시합니다.

| 타입 | 사유 |
|---|---|
| `GlobalExceptionHandler` (web-api) | 검증 실패 메시지 형식이 `"필드명: 메시지"`를 `", "`로 join(공용은 메시지만 공백 join)하고 인증 예외(`BadCredentials`/`Disabled`/`Locked`)를 각각 분리해 개별 문구를 내려주는 등 → **응답 계약 차이**. 조립 로직인 `ProblemDetails`는 공용을 쓴다 |
| `TokenService` (admin/ceo) | 인증 주체(`Admin`/`Ceo`)·`ErrorCode`(`ADMIN_*`/`CEO_*`)·조회 서비스가 전부 다름. **JWT 시크릿도 분리**(`JWT_SECRET_ADMIN` 등)되어야 하므로 통합 시 권한 상승 위험 |
| `AuthService` (admin/ceo) | 위와 동일(인증 주체 차이) |
| `SecurityConfig` (3모듈) | 필터체인·인가 정책이 모듈마다 다름 |
| `PublicPaths` (3모듈) | 공개 경로 목록이 모듈마다 전혀 다름(web은 HTTP 메서드별 허용 목록 5개 배열, admin/ceo는 인증 경로와 조건부 swagger 2개 배열). admin↔ceo가 우연히 같을 뿐 **정책 파일**이므로 통합하지 않음 |
| `ShopDetailResponse` (admin/ceo) | 필드 셋이 다름 — admin은 `createdAt`/`updatedAt`, ceo는 `trademarkImageUrl`/`hidden` → **계약 차이** |
| `ShopAmenityResponse`·`ShopListItemResponse` (admin/ceo) | 필드는 같으나 `@Schema(description)`이 "가게" vs "내 가게"로 달라 Swagger 문서가 바뀜 |
| `OrderDetailResponse` (web/admin) | `@Schema` example이 `APPROVED` vs `COMPLETED`로 다름(소비자별 대표값) |
| `ApiResponse`/`PageRequest`/`PaginationResponse`의 **모듈별 사본** | 없음 — 위 표대로 통합 완료 |

reference 구현: `api-common-module/` 전체와 이를 `implementation`으로 의존하는 3개 api 모듈, 공용 핸들러를 스캔하는 admin-api·ceo-api 부트스트랩의 `ModuleScanConfig`.

## infrastructure-module 계층 방향 규칙 (ArchUnit — `LayerRulesTest`)

**`infrastructure:jpa`에도 ArchUnit 계층 방향 규칙을 둔다.** 기존 가드 2종(`QueryResultRecordVisibilityTest`·`EmbeddedRecordComponentOrderTest`)은 수제 리플렉션 클래스패스 스캔으로 **런타임 규약**(record 가시성·`@Embedded` 컴포넌트 순서)만 지키고, 계층 방향 규칙은 `LayerRulesTest`가 맡는다 — 스캔 방식이 잘 동작하므로 두 가드를 ArchUnit으로 재작성하지 않는다.

- **`shouldNotDependOnApiModules`** — infra는 `com.tastyhouse.{webapi,adminapi,ceoapi,batch}..`뿐 아니라 **`com.tastyhouse.application..` 전체**를 의존하지 않고, 그중 `..port.out..`(이 모듈이 구현해야 하는 아웃바운드 계약)만 예외로 뺀다(`.and(not(resideInAPackage("com.tastyhouse.application..port.out..")))`) — infra는 application의 서비스·UseCase는 절대 의존하지 않지만, 자신이 구현하는 포트 인터페이스와 그 입출력 타입(`{Ctx}QueryPort`·Result·SearchCondition·`XxxLoadPort`·`XxxSavePort`)은 정당하게 참조해야 하기 때문이다. 빌드 그래프상 이미 막혀 있지만(infra는 api 모듈을 의존하지 않음) 테스트로 명시해 향후 의존 추가 시 즉시 드러나게 한다.
- **`queryShouldNotDependOnDomain`** — `com.tastyhouse.infrastructure..query..`와 봉인 조회 어댑터 3개(`SEALED_PERSISTENCE_TO_QUERY` FQN 목록 — `ProductReviewStatisticsAdapter`·`MemberReviewCountAdapter`·`KeywordCountAdapter`)는 `com.tastyhouse.domain..`을 의존하지 않는다. 쓰기 어댑터(`..persistence..`의 `XxxPersistenceAdapter`·`XxxMapper`)는 도메인 모델을 직접 다루므로 대상이 아니다. `build.gradle`이 `implementation project(':domain')`을 선언해 빌드 그래프가 막아 주지 않으므로, **"조회 DAO는 domain-free 유지" 결정을 지키는 유일한 장치**다 — 지우지 않는다. 조회 DAO가 domain-free여야 하는 이유는 읽기 계약(`*Result`·`*SearchCondition`)이 domain-free이고, DAO가 엔티티 `String` 컬럼을 그대로 투영하기 때문이다(위 [enum ↔ DB 컬럼 매핑 규칙](persistence.md#enum--db-컬럼-매핑-규칙-엔티티-enum-컬럼은-string-필드--columncolumndefinition--varcharn)).
- **`persistenceShouldNotDependOnQuery`** — read→write 단방향. **반대 방향(`..query..` → `..persistence..`)은 정상**이다(DAO가 `QXxxJpaEntity`를 static import해 조인하는 것이 조회 구현의 기본 형태). 금지하는 것은 역방향으로, write 경로가 표현용 투영에 결합되면 api 모듈에서 막아 둔 CQRS 교차 주입 금지(`commandServicesShouldNotDependOnQueryPorts`)가 infra 안쪽에서 우회된다.
- **봉인 목록 3건**: 위반은 전부 **포트 어댑터**다(`ProductReviewStatisticsAdapter`·`MemberReviewCountAdapter`·`KeywordCountAdapter`). 포트를 구현하면서 그 데이터의 소유 도메인이 이미 가진 read model을 재사용하는 형태로(예: 랭킹 집계용 리뷰 수는 리뷰 도메인 소유라 `review/query/`에 있고 랭킹 포트 어댑터가 application `port.out`의 값 타입 `application/rank/port/out/MemberReviewCount`로 옮겨 담는다), write 경로가 아니라 **포트 구현**이라 위 위험에 해당하지 않지만 패키지 위치(`..persistence..`)가 규칙 표현과 어긋나 잡힌다. `ErrorCatalogConventionTest`·`ContextBoundaryTest`와 같은 방식으로 클래스명으로 명시 제외하며 **목록은 줄어들기만 해야 한다** — 새 항목 추가는 새 위반을 승인하는 것이다. 짝 테스트 `sealedPersistenceToQueryShouldNotBeStale`(더 이상 위반하지 않는 낡은 항목 검출)·`sealedPersistenceToQueryListShouldNotBeEmpty`(전부 해소되면 봉인 장치 제거 지시)가 함께 붙는다. 이 목록(`SEALED_PERSISTENCE_TO_QUERY`)은 `queryShouldNotDependOnDomain`의 대상에도 더해진다 — `..persistence..` 패키지에 있지만 성격은 조회 어댑터라 domain-free를 지켜야 하기 때문이다.
- **`queryAdaptersShouldNotUseTuple`** — jpa 클래스는 `com.querydsl.core.Tuple`·`QTuple`·`MappingProjection`에 의존하지 않는다. 다중 컬럼 select는 `Projections.constructor`로 public `XxxRow` record(같은 `<ctx>/query/`, 공용은 `shared/query/`)에 투영한다. Tuple은 타입 없는 행이라 `row.get(0, X.class)` 같은 위치 접근이 순서가 어긋나도 컴파일되기 때문이다. 2컬럼 key→value 수집도 예외 없이 Row로 투영한다([결정 0039](../../infrastructure/jpa/AGENTS.md#decision-0039)). 짝으로 `ProjectionConstructorMatchingTest`가 같은 패키지 투영 대상도 해석해, `import` 없는 Row의 인자 개수·순서도 검사한다(상세 `infrastructure/jpa/AGENTS.md`).
- **`allowEmptyShould(true)`를 쓰지 않는다** — api 모듈 4개와 동일하게 공허 통과를 허용하지 않는다.

reference 구현: `infrastructure/jpa/src/test/.../architecture/LayerRulesTest`. 같은 모듈의 수제 가드 `QueryResultRecordVisibilityTest`·`EmbeddedRecordComponentOrderTest`와 역할이 겹치지 않는다 — 이쪽은 **계층 방향**만 본다.

## 모듈 경계 규칙 (계층 × 앱 2차원 + 기술별 infrastructure)

**모듈 경계는 "계층 × 앱" 2차원이고, `infrastructure`는 기술별로 나뉜다.** 아래가 배치 기준이다.

| 두어야 할 곳 | 기준 |
|---|---|
| `domain` | 도메인 모델·VO·이벤트 타입·불변식·포트 없는 순수 계산기/정책(순수 POJO, 프레임워크-프리). write 포트·출력 포트·포트 주입 도메인 서비스는 두지 않는다(→ application) |
| `application-core` + `{web,admin,ceo,batch}-application` | 유스케이스 — `<ctx>/port/in/` + 유스케이스 서비스 + 읽기 계약 `<ctx>/port/out/` + 도메인 이벤트 리스너 `<ctx>/listener/`(코어 전용) + write 포트 `<ctx>/port/out/write/`(`XxxLoadPort`·`XxxSavePort` — 도메인 타입 시그니처, 구현은 jpa). 앱 하나만 쓰는 `port/in`·서비스·앱 전용 SPI는 앱 모듈, 나머지는 코어. `response/`는 없다(api 모듈 소유). **infra를 컴파일 클래스패스에 두지 않는다** |
| `{web,admin,ceo}-api` · `batch-module` | 인바운드 어댑터 — 컨트롤러/`@Scheduled` 트리거 + `request/`·`response/` + config·security 정책 + 부트스트랩 |
| `infrastructure:jpa` | write 포트의 JPA 어댑터(`XxxPersistenceAdapter` — 도메인 모델 직접 사용, 변환은 `XxxMapper`) + `{Ctx}QueryPort` 구현 DAO. 리스너·도메인 서비스 등록·이벤트 발행 어댑터는 없다(application 소유). 의존은 `domain` `implementation` + `application-core` `implementation`(`port.out`만 참조). **조회 DAO(`..query..`)는 domain을 모른다**(`queryShouldNotDependOnDomain`) |
| `infrastructure:mybatis` | notice 레거시 MyBatis 구현(쓰기+조회) — web-api·admin-api가 직접 의존, 주입 대상은 JPA 쪽 `@Primary` |
| `infrastructure:mysql` | MySQL 드라이버·HikariCP·datasource·`spring.sql.init` 설정(`application-mysql.yml`) — 자바 코드 없음 |
| `infrastructure:persistence` | 코드 없는 조립 모듈 — `runtimeOnly` jpa + mysql, `application-mysql.yml`·`application-jpa.yml`을 import하는 `application-persistence.yml`. 4앱이 의존하는 DB 좌표. mybatis는 조립하지 않는다 |
| `infrastructure:redis` | Redis 연결·`StringRedisTemplate` + rate limit 카운터 + 토큰 저장소 어댑터 3종. domain을 모른다(구현하는 포트는 `security-core` 소유) |
| `infrastructure:restclient`와 벤더 13모듈·조립 스타터 5개 | 외부 연동 — HTTP 코어(`restclient`), 벤더 구현(`firebase`·`aws-s3`·`aws-ses`·`aws-sns`·`kakao-oauth`·`naver-oauth`·`apple-oauth`·`facebook-oauth`·`tosspayments`·`javamail`·`solapi`·`bbq`·`admdongkor`), 벤더를 고르는 코드 없는 스타터(`file-storage`·`oauth`·`pg`·`mail`·`sms`). 앱별 조립은 위 [모듈 지도](#모듈-지도-모듈-재편-완료--application-모듈-통합--external-분리--앱-모듈-재분리) |
| `security-core` | 여러 앱이 공유하는 **서블릿-프리 보안 코어** — `JwtTokenProvider`(서명/파싱) + 토큰 저장소 **포트** 3종 + rate limit 카운터 **포트** `RateLimitCounterPort`(Redis 구현은 모두 `infrastructure:redis`). `{web,admin,ceo}-application`이 서블릿 스택 없이 의존할 수 있는 대상 |
| `security-module` | 여러 앱이 공유하는 **서블릿 결합 보안** 관심사 — JWT 인증 필터·`JwtAuthenticationEntryPoint`·`JwtAccessDeniedHandler`. `security-core`를 `api`로 재노출 |
| `api-common-module` | 여러 앱이 공유하는 **HTTP 플럼빙** — `ApiResponse`·`PaginationResponse`·`PageRequest`·`GlobalExceptionHandler`(admin·ceo 공용)·rate limit 표현 계약 |

- **infrastructure를 기술별로 나누는 이유**: 모듈 하나가 "infrastructure = DB"라는 암묵 전제를 만들지 않게 한다. **순수 인프라 기술이면 `infrastructure:{기술}`**에 두고, `security-module`에 남는 기준은 "Redis를 쓰는가"가 아니라 **"보안 관심사인가"**다. 토큰 저장소는 보안 관심사인 *계약*(포트 3종)이 `security-core`에, `StringRedisTemplate`으로 키를 조립하는 *구현*이 `infrastructure:redis`의 `token` 패키지에 있다 — 관심사의 귀속과 기술 구현의 귀속은 다른 층위다.
- **driven 어댑터는 `infrastructure:{기술}` 아래에 둔다** — DB·Redis뿐 아니라 외부 시스템 연동도 포함한다. 이 저장소에서 `-api` 접미어는 인바운드 어댑터(`web-api`·`admin-api`·`ceo-api`)를 뜻하므로 아웃바운드 클라이언트 모음에 `-api`를 붙이지 않는다. 자바 패키지는 [infrastructure 패키지 규칙](#infrastructure-패키지-규칙-루트--모듈명)대로 모듈명을 따른다.
- **외부 연동을 벤더·채널별 모듈로 나누는 이유**: 앱이 실제로 쓰는 어댑터만 배포 산출물에 싣기 위해서다 — admin-api·ceo-api가 실제로 쓰는 외부 연동은 파일 저장 하나뿐인데 한 모듈로 묶으면 OAuth 4종·Toss·메일·SMS·크롤링과 Firebase Admin·AWS SDK를 통째로 받는다. 공통 자산은 코어 `restclient`에 두고 벤더가 그것을 의존하므로 분리 비용이 작다. `build.gradle` 보일러플레이트가 모듈마다 복제되지만, 앱이 안 쓰는 SDK를 산출물에서 빼는 이득이 크다([결정 0016](../../AGENTS.md#decision-0016)).
  - **AWS 어댑터도 어댑터 단위로 나눈다(`aws-s3`·`aws-ses`·`aws-sns`)**: SES/SNS/S3는 공유하는 설정 코드가 없고, 한 모듈로 묶으면 S3만 쓰려는 앱에도 메일·SMS 의존이 실린다. 지금 `aws-s3`는 `application-core` + `spring-cloud-aws-starter-s3`, `aws-ses`·`aws-sns`는 `web-application` + awssdk SDK만 의존하고, 세 모듈 모두 어느 앱도 의존하지 않는다(컴파일만 검증). spring-cloud-aws BOM은 그것을 쓰는 `infrastructure/aws-s3/build.gradle`에만 있다(ses·sns는 awssdk BOM). 전환 절차는 각각 `infrastructure/aws-s3/AGENTS.md`·`infrastructure/aws-ses/AGENTS.md`·`infrastructure/aws-sns/AGENTS.md`([결정 0022](../../AGENTS.md#decision-0022)).
  - **외부 연동을 `infrastructure:jpa`에 흡수하지 않는다**: "QueryDSL이 갇힌 DB 어댑터"라는 정체성이 훼손된다.
- **도메인 포트 없는 공유 기술은 별도 공유 모듈이 소유한다**: api 모듈들이 공유하지만 그에 대응하는 포트가 application에 없는 기술(JWT 인증·rate limit 표현 계약 등)은 `infrastructure:jpa`에 넣지 않고 `security-module`·`api-common-module` 같은 공유 모듈(`java-library`, bootJar 비활성)에 둔다. 판별 기준은 **대응 포트가 있는가**다 — 외부 연동 모듈은 `MailSenderPort`·`SmsSenderPort`·`FileStoragePort` 같은 포트를 구현하므로 infrastructure이고, rate limit 표현 계약은 HTTP 관심사라 `api-common-module`이다. 이 공유 모듈이 소비하는 설정값은 모듈 자신의 `application-{모듈}.yml`이 소유하고 앱이 `spring.config.import`로 로딩한다 — 로깅도 같다: `logging-module`이 `application-logging.yml`(콘솔 패턴·root/`com.tastyhouse.logging` 레벨 `${API_BODY_LOG_LEVEL:INFO}`·p6spy 로그 포맷(바인딩 값 없는 `effectiveSqlSingleLine` 기본))을 소유하고 web/admin/ceo-api가 import한다(batch-module은 HTTP 요청이 없어 p6spy를 `exclude`로 끊고 자체 `logging:`을 쓴다). 상세는 `logging-module/AGENTS.md`. springdoc 스위치도 같다: `api-common-module`이 `application-api-common.yml`(`springdoc.api-docs.enabled`·`springdoc.swagger-ui.enabled` = `${SPRINGDOC_ENABLED:false}`)을 소유하고 web/admin/ceo-api가 import한다.
- **JWT 인증 메커니즘은 `security-core`·`security-module`이 소유한다**: 공용 `JwtTokenProvider`는 `@Component`가 아닌 파라미터형 POJO로, principal 식별자 클레임명(`memberId`/`adminId`)과 principal 재구성 팩토리(`JwtPrincipalFactory`)를 생성자로 받아 앱별 차이를 흡수한다 — 각 앱은 이를 상속한 얇은 `@Component` 하위 클래스(`{web,admin,ceo}-application`의 `Member`/`Admin`/`CeoJwtTokenProvider`)로 등록하고, `JwtAuthenticationFilter`(POJO)는 `SecurityModuleConfig`가 그 provider 빈과 `BlacklistRepository` 포트로 빈 등록한다. 정책(`SecurityConfig`/`PublicPaths`/`CustomUserDetails`/`UserDetailsService`/`TokenService`)은 각 앱에 있고, `CustomUserDetails`는 `JwtPrincipal`을 구현해 식별자를 노출한다. **web·admin·ceo의 `jwt.secret`은 반드시 서로 다른 환경변수(`JWT_SECRET_WEB`·`JWT_SECRET_ADMIN`·`JWT_SECRET_CEO`)를 쓴다** — 동일 시크릿이면 회원 access 토큰이 admin 인증을 통과하는 권한 상승이 발생하므로, admin은 인가 체인도 `.anyRequest().hasAnyRole("ADMIN","SUPER_ADMIN")`로 강화한다.
- **컨텍스트별 분할은 하지 않는다**: 25개 컨텍스트의 수평 경계는 모듈이 아니라 `domain`의 ArchUnit `ContextBoundaryTest`(봉인 목록)가 담당한다. 위 [인바운드 포트 절](domain-model.md#인바운드-포트usecase-인터페이스를-도입한다--완전-매핑-전략) 참고.

reference 구현: `notice` 도메인 — 순수 모델 `domain/.../notice/model/Notice`(`of`/`reconstitute`), 어댑터 `infrastructure/jpa/.../notice/persistence/`(`NoticeJpaEntity`/`NoticeJpaMapper`/`NoticeJpaRepository`/`NoticeJpaPersistenceAdapter`), 명시적 save `admin-application`의 `NoticeUpdateService`·`NoticeDeleteService`, 순수 단위 테스트 `domain/src/test/.../notice/model/NoticeTest`. `banner` 도메인 — 구현 1개 기본형(`BannerJpaEntity`/`BannerMapper`/`BannerJpaRepository`/`BannerPersistenceAdapter`). 상세는 `infrastructure/jpa/AGENTS.md`.

## 컴포지션 루트 규칙 (조립은 실행 앱 모듈의 것 — 챕터 03)

**실행 앱 모듈(`{web,admin,ceo}-api`·`batch-module`)은 인바운드 어댑터와 컴포지션 루트(Main 컴포넌트)를 겸임한다.** Clean Architecture에서 Main은 가장 바깥 원에 있는 유일한 "모든 구체를 아는" 지점이며, 이 저장소에서 그것은 각 앱의 `{Xxx}Application` 클래스 + `config/` 디렉터리 + `build.gradle`의 `runtimeOnly` 선언 묶음이다. 어떤 어댑터 구현을 쓸지 결정하는 코드는 **여기 말고 어디에도 두지 않는다.**

### `runtimeOnly project(':infrastructure:*')`·`':logging-module'` 선언은 앱 모듈에만 둔다

어댑터 선언이 4개 앱에 흩어져 반복되는 것이 눈에 거슬려 `application`이나 `domain`로 내리고 싶어지지만, **셋 다 막힌 길이다.**

- **(a) Gradle 순환**: 구현 모듈이 자신이 구현하는 포트의 소유 모듈을 이미 의존한다 — `infrastructure:jpa`·`:tosspayments`는 `:application-core`을, `:{kakao,naver,apple,facebook}-oauth`·`:javamail`·`:solapi`·`:aws-ses`·`:aws-sns`는 `:web-application`을, `:bbq`·`:admdongkor`는 `:batch-application`을(위 [실행 앱·벤더의 의존](#실행-앱벤더의-의존) 표). 또 자바 코드가 있는 외부 연동 모듈 대부분이 `:domain`을 이미 의존한다(예외는 코드 없는 스타터 `:file-storage`·`:oauth`, 코어 `:restclient`, 도메인 타입을 쓰지 않는 `:kakao-oauth`·`:naver-oauth`). 포트를 소유한 모듈이 구현 모듈을 되받으면 그 자리에서 순환이다.
- **(b) `application-core`는 4앱 공유 모듈이다**: 앱마다 다른 어댑터 선택을 담을 자리가 없다. 게다가 [클래스패스 존재 = 활성화](#클래스패스-존재--활성화-원칙)이므로(앱 `ModuleScanConfig`의 `infrastructure` 스캔이 그 활성화를 한다), 공유 모듈에 `:infrastructure:oauth`를 걸면 web 전용 벤더 빈 4종이 admin·ceo·batch에서도 발화하고, 벤더 record 검사의 `IllegalStateException`으로 세 앱 **기동이 실패**한다.
- **(c) 방향 역전**: 포트를 소유한 모듈이 그 포트의 구현 모듈을 의존하는 것은 의존성 역전 원칙 자체를 뒤집는 것이다.

**앱별 목록이 서로 다르다는 사실 자체가 "이것은 앱의 선언"이라는 증거다** — `runtimeOnly` 선언 기준(`logging-module` 포함) web 9개 / admin 5개 / ceo 4개 / batch 6개이며 겹치는 것은 `persistence`·`file-storage`·`logging-module` 셋뿐이다([앱별 의존 표](#앱별-의존-전환-후--runtimeonly로-하향)). 공통 부분만 뽑아 올리려는 시도는 나머지를 다시 앱에 남기므로 선언 위치만 둘로 쪼갤 뿐이다.

### `runtimeOnly`가 "어댑터를 모른다"의 구현이다

`runtimeOnly`는 `compileClasspath`에서 그 모듈을 빼므로, 컨트롤러가 `import com.tastyhouse.infrastructure..`를 쓰면 **컴파일 에러**가 난다. 헥사고날 경계가 규약이 아니라 빌드로 강제되는 지점이다.

**뒤집어 말하면, 이 선언을 지운다고 앱이 "더 모르게" 되는 것이 아니다** — fat jar에서 어댑터 jar가 통째로 빠져 포트를 주입받을 구현이 없어지고 기동이 실패한다. 조립 선언은 지워야 할 결합이 아니라 컴포지션 루트가 가져야 할 유일한 지식이다.

### 앱이 가질 수 있는 조립 코드의 상한

**부트스트랩 중첩 스캔 클래스 2개 — `ApplicationLayerScanConfig`(필터 없는 `com.tastyhouse.application` 스캔)와 `ModuleScanConfig`(라이브러리 모듈 패키지 문자열 스캔) — + `{앱}-application` 의존 1줄 + `application.yml`의 앱별 파라미터**(`jwt.*`·`security.token-store.key-prefix`·시드 자격증명)가 상한이다. 기준점은 `batch-module`로, `config/` 디렉터리가 아예 없고 부트스트랩 중첩 클래스 2개만 갖는다. `ModuleScanConfig`는 클래스 참조 없이 패키지 문자열만 가지므로 `runtimeOnly` 경계(어댑터를 모른다)를 깨지 않는다.

허용되는 앱 `@Configuration`은 두 종류뿐이다.

- **정책** — `SecurityConfig`·`PublicPaths`(web·admin·ceo 각자)와 `OpenApiConfig`(web만)이다. 앱마다 값이 실제로 다른 결정이라 공유할 수 없다([복제 유지 허용 목록](#복제를-유지하는-것-허용-목록--통합-금지)). `AsyncConfig`(`@EnableAsync`)는 앱이 아니라 코어 `application-core`의 `shared/config/AsyncConfig`가 소유한다 — `@Async` 리스너가 코어에 있어 4앱 공통 결정이기 때문이다. `@EnableAsync`가 앱 모듈에 있으면 `LayerRulesTest#appModuleShouldNotEnableAsync`가 실패한다([결정 0048](../../application-core/AGENTS.md#decision-0048)).
- **부트스트랩 시드** — `AdminSeeder`·`CeoSeeder`(각 앱의 `*SeedProperties`와 한 쌍). UseCase만 주입받고 어댑터 타입을 모른다.

**앱 `@Configuration`이 라이브러리 타입을 직접 참조해야 한다면, 그것은 라이브러리가 파라미터를 프로퍼티로 받지 않는다는 신호다.** 이때 앱에 서드파티 의존을 추가해 해결하지 말고, **라이브러리 쪽 설정 클래스가 그 조립을 흡수할 수 있는지 먼저 검토한다.** 예: 앱별 토큰 저장소 키 접두사는 `RedisTokenStoreProperties` 프로퍼티(`security.token-store.key-prefix`)로 받고, JWT 필터 등록은 `SecurityModuleConfig`의 `@Bean`이 맡는다 — 그래서 앱에 `config/jwt/` 디렉터리가 없다(위 [함정 2](#후속-작업자가-밟기-쉬운-함정-2가지) 참고).

### 비채택 대안과 재고 조건

- **부트스트랩 모듈 분리** (4앱 공통 부트스트랩을 별도 모듈로): 지금 공통분은 `@SpringBootApplication`과 스캔 중첩 클래스(4앱이 글자까지 같은 틀 4벌)뿐이라 모듈 하나를 신설해 얻는 것이 없다. **재고 조건** — 같은 부트스트랩을 공유하는 두 번째 인바운드 어댑터(같은 앱의 gRPC·CLI 진입점 등)가 생기거나, `config/`가 정책이 아닌 조립 코드로 자라날 때, 또는 중첩 스캔 클래스가 단순 패키지 스캔 이상으로 자라날 때.
- **앱별 런타임 스타터** (`web-runtime` 같은 모듈이 web의 9개 런타임 모듈을 묶어 노출): [스타터 기준](#벤더-선택은-앱이-아니라-스타터-모듈이-한다-챕터-03)의 "여러 앱이 같은 조합을 반복 선언한다"를 충족하지 못한다(앱마다 조합이 다르므로 앱당 스타터 1개, 곧 이름만 바꾼 재선언이다). 더 나쁘게는 [runtimeClasspath 감사표](#앱별-runtimeclasspath-감사표-4--어떤-auto-config가-어느-앱에서-발화하는가)가 세는 인벤토리를 한 겹 숨겨, 어떤 모듈의 빈이 어느 앱에 뜨는지를 `build.gradle`만 봐서는 알 수 없게 만든다.

### [존재] 사례 해설 — `@RateLimit`의 앱 배선은 스캔 목록 1항목이다

횡단 관심사를 어댑터가 쓰면서도 앱에 조립 코드가 생기지 않는 표준 형태이므로 새 횡단 관심사를 도입할 때 이 3분할을 따른다.

| 조각 | 소유 | 앱이 아는 것 |
|---|---|---|
| 표현 계약 — `@RateLimit`·`RateLimitAspect`·`RateLimitException` | `api-common-module` | 컨트롤러에 붙이는 애노테이션 1개 |
| 카운터 계약 — `RateLimitCounterPort` | `security-core` | 없음(서블릿-프리 보안 계약이라 토큰 저장소 포트와 같은 모듈에 둔다)([결정 0023](../../security-core/AGENTS.md#decision-0023)) |
| 카운터 구현 — `RedisRateLimitCounter` | `infrastructure:redis` | 없음(`runtimeOnly`) |
| 등록 — `ApiCommonRateLimitConfig` | `api-common-module` | 앱 `ModuleScanConfig`의 `apicommon.ratelimit` 스캔 목록 1항목(빈 존재 조건 없음 — 스캔하는 web·admin·ceo는 전부 Redis 카운터를 갖는다) |

의존 방향은 `api-common-module` → `security-core` ← `infrastructure:redis`이며, 구현(redis)과 표현(api-common)이 main·test 클래스패스 어디에서도 서로를 모른다. 앱 배선은 **`ModuleScanConfig`의 `"com.tastyhouse.apicommon.ratelimit"` 문자열 1항목**이다 — 그 목록에 넣은 앱(web·admin·ceo, 전부 Redis 카운터 보유)에서만 aspect가 등록된다. 앱은 `@RateLimit`을 붙이고 패키지 이름 하나를 적을 뿐, "Redis로 센다"는 것은 모른다.

## 시크릿 파일 로딩 규칙 (configtree — 경로 주입 금지, 내용 주입)

**서비스 계정 키 등 자격증명 "파일"은 경로를 환경변수로 주입하지 않고, Spring Boot `configtree:`로 파일 내용을 프로퍼티로 흡수합니다.** 과거 `FIREBASE_SERVICE_ACCOUNT_PATH=file:backend/json/...`(리포 루트 기준 상대경로)를 `ResourceLoader.getResource()`로 읽었는데, `file:` 접두어의 상대경로는 `UrlResource`가 **JVM 작업 디렉터리(CWD) 기준**으로 해석하므로 실행 방식(`gradlew -p backend` vs `cd backend && gradlew`, `java -jar`의 실행 위치, systemd `WorkingDirectory`)마다 성패가 갈렸습니다 — 실제로 `-p backend`로 기동한 admin-api/web-api가 `backend/backend/json/...`을 찾다 부팅 실패한 장애 선례가 있습니다. `java -jar`의 CWD는 표준화되어 있지 않으므로(공식 문서상 실행 방식마다 다름), **CWD에 의존하는 경로 설계 자체를 금지**합니다.

- **메커니즘**: `infrastructure:firebase`의 `application-firebase.yml`이 `spring.config.import: optional:configtree:${SECRETS_DIR:/etc/tastyhouse/secrets}/`를 선언합니다. 디렉터리 트리의 각 파일이 "상대경로 = 프로퍼티 키, 파일 내용 = 값"으로 Environment에 흡수됩니다(Docker/K8s secret 마운트와 동일한 공식 패턴).
- **파일 배치 규약**: `{SECRETS_DIR}/firebase/service-account` (확장자 없음) → `firebase.service-account` 프로퍼티에 JSON 원문 전체가 담깁니다. 새 시크릿 파일도 같은 방식으로 `{도메인}/{용도}` 경로에 둡니다.
- **로컬 개발**: 시크릿은 `backend/secrets/`(gitignore 대상)에 두고, `backend/.env`의 `SECRETS_DIR`에 그 **절대경로**를 지정합니다. 운영은 배포 환경변수 `SECRETS_DIR`(기본값 `/etc/tastyhouse/secrets`)로 주입합니다.
- **소비 코드는 경로가 아니라 내용을 받습니다**: `FirebaseStorageProperties.serviceAccountJson`이 JSON 문자열을 바인딩받고, `FirebaseStorageConfig`가 `ByteArrayInputStream`으로 SDK에 전달합니다. `ResourceLoader`/`FileInputStream`으로 자격증명 파일을 직접 여는 코드를 새로 만들지 않습니다.
- **`optional:` + 명확한 실패**: configtree import는 `optional:`이라 디렉터리가 없어도 부팅이 진행되며, 값 부재는 소비 지점(`FirebaseStorageConfig`)이 SECRETS_DIR 안내를 담은 `IllegalStateException`으로 실패시킵니다 — placeholder 해석 오류 같은 불친절한 실패를 남기지 않습니다.
- **`classpath:` 동봉 금지**: 자격증명을 리소스로 옮기면 jar·이미지에 키가 박히므로 쓰지 않습니다.

reference 구현: `infrastructure:firebase`의 `application-firebase.yml`(configtree import), `firebase/FirebaseStorageProperties`(`serviceAccountJson`)·`FirebaseStorageConfig`(내용 기반 초기화 + 부재 시 명확한 실패), `backend/.gitignore`의 `secrets/`.
