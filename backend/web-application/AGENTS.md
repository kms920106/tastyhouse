# web-application

**web(사용자 모바일 웹, `web-api`) 하나만 쓰는 application 계층을 담는 앱 모듈.** 앱 마커 제거로 신설됐다. 과거에는 이 코드가 `application` 한 모듈 안에서 `@WebApp` 마커로 구분됐으나, 지금은 **이 모듈에 있다는 사실 자체가 "web 소속"** 이다. 5모듈 공통 규칙의 정본은 `backend/application-core/AGENTS.md`(코어)이고, 모듈 지도와 배치 기준은 `backend/docs/conventions/modules.md`의 "앱 모듈 경계 규칙" 절이다. 이 문서는 요약만 둔다.

## 무엇이 여기 사는가

- web 전용 `@Service`/`@Component` 빈 — 유스케이스당 서비스 1개(`{도메인}{동작}Service`/`{도메인}{관점}QueryService`, 예: `payment/service/PgPaymentConfirmService`·`payment/service/PaymentDetailQueryService`. 유스케이스 분리 전의 `{도메인}CommandService`/`{도메인}QueryService` 쌍과 파사드 `MemberService`는 하나도 남지 않았다)와 web만 쓰는 도메인 서비스(예: `MailVerificationService`·`SmsVerificationService`·`PaymentCancellationService`)
- UseCase 인터페이스와 Command record(`<ctx>/port/in/`)
- **web 전용 SPI 포트**(구현 벤더가 web에만 조립되는 포트):
  - `emailverification.port.out.{MailSenderPort,MailSendResult}` — 구현 `infrastructure:javamail`·`aws-ses`
  - `phoneverification.port.out.{SmsSenderPort,SmsSendResult,SmsSendFailure}` — 구현 `infrastructure:solapi`·`aws-sns`
  - `auth.port.out.{SocialOAuthClientPort,SocialAuthorization,SocialCredential,SocialOAuthResult,SocialOAuthFailure,SocialProfile,SocialProvider}` — 구현 `infrastructure:{kakao,naver,apple,facebook}-oauth`
- **소셜 로그인은 `auth/service/SocialOAuthClientRouter`(package-private `@Component`) + `SocialLoginService`(package-private `@Service`) 1벌이다.** 라우터는 `List<SocialOAuthClientPort>`를 `SocialProvider` 키 `EnumMap`으로 묶고(같은 provider 중복이거나 `SocialProvider.values()` 누락이면 생성 시 `IllegalStateException` — 기동 시점 완전성 검사) `resolve(provider)`만 제공하며 포트를 구현하지 않는다(PG `PgPaymentGatewayRouter`와 달리 소비처가 이 패키지 하나라 라우팅 포트를 두지 않는다). `Member{Kakao,Naver,Apple,Facebook}LoginService`·`MemberSocialSignUpService`·`MemberSocialAccountLinkService`는 이 서비스에 위임만 한다. provider별 차이는 인자 구성(네이버 `state`, 페이스북 access token)과 `SocialOAuthFailures#tempTokenExpired`, `SocialLoginService#accountNickname`(페이스북은 `SocialProfile.nickname`이 없어 이름을 저장)에만 있다 — 쌍별 diff 조사와 보존 근거는 `docs/tasks/social-login-router/backend.md`. 임시토큰은 security-core `SocialTempTokenRepository` 1개에 `SocialTempTokenProvider`로 구분해 저장한다(`SocialTempTokenProvider.valueOf(provider.name())` — 상수 일치는 코어 `EnumCodeConstantsTest`가 지킨다). ([결정 0050](../infrastructure/oauth/AGENTS.md#decision-0050))
- 자바 패키지는 코어와 같은 `com.tastyhouse.application.<ctx>..`다(split package). 클래스를 코어와 이 모듈 사이로 옮겨도 import는 바뀌지 않는다.

## 의존

- `api project(':application-core')` — 코어(공유 도메인 서비스·`port.out` 계약·리스너·`shared/**`)를 이 모듈의 소비자에게 함께 노출한다.
- `implementation project(':domain')`, `implementation project(':security-core')`, 그리고 `spring-security-core`·`spring-web`·`jackson-databind`·`spring-tx`.
- **이 모듈을 의존하는 쪽**: `web-api`(`implementation`), 그리고 위 SPI 포트를 구현하는 벤더 모듈 `infrastructure:{kakao,naver,apple,facebook}-oauth`·`javamail`·`solapi`·`aws-ses`·`aws-sns`.
- **PG 포트·라우터는 이 모듈이 아니라 코어에 있다** — `payment.port.out.{PgProviderGatewayPort,PgPaymentGatewayPort,PgCancelResult,PgCancelFailure,PgCancelLookupResult,PgCancelLookupStatus,PgProviderCode}`와 `payment/service/PgPaymentGatewayRouter`는 web(승인·취소)과 batch(주기 대사)가 함께 쓰므로 `application-core` 소유이고, 구현 벤더 `infrastructure:tosspayments`도 이 모듈이 아니라 `:application-core`를 의존한다. 이 모듈의 `PgPaymentConfirmService`·`PaymentCancelService`는 코어 포트를 주입받는다([결정 0061](../../docs/domain/payment.md#decision-0061)).
- **결제 취소(`payment/service/PaymentCancelService` — 코어 `PaymentCancellationProcessor`에 회원 행위자로 위임만 한다)의 PG 실패 분류·조회 복구·로그 마커 규칙**은 `application-core/AGENTS.md`의 "PG 승인·실패 반영은 결제 행을 잠그고…" 절에 있다(5모듈 공통 규칙 정본). 마커 상수(`PG_CANCEL_NOT_FOUND`·`PG_CANCEL_UNKNOWN` 포함)는 코어의 `payment/service/PaymentLogMarkers`를 같은 패키지로 참조한다 — 이 모듈에 같은 이름의 클래스를 만들지 않는다(`SplitPackageUniquenessTest`).
- **다른 앱 모듈(`admin`·`ceo`·`batch-application`)을 의존하지 않는다.** 앱 간 수평 의존을 컴파일러가 막는 것이 이 모듈이 존재하는 이유다.

## 규칙

- **`@Configuration`과 도메인 이벤트 리스너(`@TransactionalEventListener`)를 여기 두지 않는다** — 코어에만 둔다(`backend/application-core/src/test/java/com/tastyhouse/application/architecture/LayerRulesTest.java` → `listenersAndConfigsShouldResideInCore`). 리스너가 앱 모듈에 있으면 다른 앱이 같은 이벤트를 발행할 때 후속 처리가 조용히 사라진다.
- **빈이면 `@Service`/`@Component`를 단다.** 앱 마커는 없다.
- **유스케이스 하나 = 포트 하나 = 서비스 하나다.** 포트(`<ctx>/port/in/*UseCase`)는 추상 메서드 1개, 서비스는 그 포트 1개만 구현하고 이름은 포트명의 `UseCase`→`Service`, 생성자를 뺀 public 메서드는 1개다. 가드는 코어 `backend/application-core/src/test/java/com/tastyhouse/application/architecture/LayerRulesTest.java`의 `useCaseServicesShouldImplementExactlyOneUseCase`·`useCasesShouldDeclareSingleOperation`·`useCaseServiceNameShouldMatchPort`·`useCaseServicesShouldHaveSinglePublicOperation`이고, 명령/조회 판별은 testFixtures `UseCaseServices`(구현 포트명이 `QueryUseCase`로 끝나면 조회)다. 근거는 `backend/application-core/AGENTS.md`의 봉인·가드 목록 "유스케이스 서비스 1:1 규칙 4종" 항목이다. 여러 연산이 함께 쓰는 로딩·검증은 같은 패키지의 `{도메인}{명사}Reader`/`Validator`(`@Component`)로 뺀다 — 이 협력 빈은 `ServiceContextBoundaryTest`의 검사 대상이 된다.
- **이 모듈 전용 에러코드는 `WebErrorCode`(`backend/web-application/src/main/java/com/tastyhouse/application/shared/exception/WebErrorCode.java`)에 둔다; 두 번째 앱이 쓰면 코어 `ApplicationErrorCode`로 올린다.** 예외는 `ApplicationException(WebErrorCode.X)`로 던진다. 규칙 정본은 `backend/application-core/AGENTS.md`의 봉인·가드 목록 "에러 카탈로그 가드" 항목이다.
- **두 번째 앱이 쓰게 되면 코어로 옮긴다.** 이 모듈에는 web 하나만 쓰는 것만 둔다.
- **web 전용 SPI 포트를 코어로 옮기지 않는다.** 코어로 가면 admin·ceo·batch의 코어 빈이 그 포트를 주입해도 컴파일이 통과하고, 구현이 없는 앱에서 기동 시점에야 실패한다. 여기 있으면 코어가 import하는 순간 컴파일 에러다.
- **이 모듈에는 앱 소속 표식 리소스가 없다.** `web-api`의 스캔(`ApplicationLayerScanConfig`)은 필터 없이 `com.tastyhouse.application`을 훑으므로, 클래스패스에 다른 앱 모듈이 섞이면 그 앱의 빈이 전부 뜬다("클래스패스 존재 = 활성화"). `web-api`의 `ApplicationModuleClasspathTest`가 `com.tastyhouse.application` 클래스의 출처 모듈 집합이 `{application, web-application}`인지를 `ModuleOrigin`으로 판정해 그 사고를 막는다. 과거에는 `src/main/resources/META-INF/tastyhouse/application-module.properties`(`app=web`) 표식으로 판정했으나 삭제했다.
- 아키텍처 테스트(ArchUnit)는 이 모듈이 아니라 코어 `application`의 테스트에 있다. 코어가 `testImplementation project(':web-application')`로 이 모듈을 본다.
- 공유 테스트 더블은 코어 testFixtures의 `com.tastyhouse.testsupport.<ctx>..`에 있다(`testImplementation(testFixtures(project(':application-core')))`).
- **UseCase 구현 서비스·협력 서비스(`..service..`의 모든 class)·리스너는 package-private이다**(`public` 금지 — 다른 패키지가 import해야 하는 협력 서비스만 예외로 허용 목록 `PUBLIC_BY_NECESSITY`에 등재). 가드는 코어 `backend/application-core/src/test/java/com/tastyhouse/application/architecture/LayerRulesTest.java`의 `useCaseImplementationsShouldNotBePublic`·`serviceClassesShouldNotBePublic`·`publicByNecessityShouldStillBePublic`·`listenersAndConfigsShouldNotBePublic`이고, 정본은 `backend/application-core/AGENTS.md`의 봉인·가드 목록 "UseCase 구현 서비스·리스너·설정에 `public`을 붙이지 않는다" 항목이다.
- **탈퇴 회원의 토큰 갱신은 `refresh` 시점의 회원 상태 검사로 막는다** — `backend/web-application/src/main/java/com/tastyhouse/application/auth/token/MemberTokenService.java`의 `refresh`는 토큰 타입이 `REFRESH`가 아니면 `AUTH_REFRESH_TOKEN_INVALID`로 거부하고, memberId 클레임의 회원이 없거나 `DELETED`이면 Redis의 refresh token을 지운 뒤 `AUTH_REFRESH_TOKEN_EXPIRED`(일반 만료와 같은 코드)로 거부한다. 탈퇴 시 `invalidateSession`이 refresh token을 지우는 것은 1차 방어일 뿐이고 이 상태 검사가 본 방어선이다. admin-api의 강제 탈퇴(`MemberManagementWithdrawService`)는 Redis 키 접두사가 `admin:`이라 web 회원의 `rt:{username}` 키를 지울 수 없기 때문이다. `SUSPENDED`는 거부하지 않는다(정지 회원 차단 정책이 정해지지 않았다).
- **탈퇴 회원의 비밀번호 로그인은 `UsernameNotFoundException`으로 거부한다** — `backend/web-application/src/main/java/com/tastyhouse/application/auth/security/CustomUserDetailsService.java`의 `loadUserByUsername`은 `DELETED` 회원을 없는 회원처럼 취급한다. 자동 구성된 `DaoAuthenticationProvider`가 이 예외를 `BadCredentialsException`으로 바꿔 비밀번호 오류와 똑같은 401이 나간다. `MemberUserDetails#isEnabled=false`(`DisabledException`)로 막지 않는다 — 그 검사는 비밀번호 확인 전에 돌아 비밀번호를 몰라도 탈퇴 계정인지 드러나기 때문이다.
