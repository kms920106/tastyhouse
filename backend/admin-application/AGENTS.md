# admin-application

**admin(관리자, `admin-api`) 하나만 쓰는 application 계층을 담는 앱 모듈.** 앱 마커 제거로 신설됐다. 과거에는 이 코드가 `application` 한 모듈 안에서 `@AdminApp` 마커로 구분됐으나, 지금은 **이 모듈에 있다는 사실 자체가 "admin 소속"** 이다. 5모듈 공통 규칙의 정본은 `backend/application-core/AGENTS.md`(코어)이고, 모듈 지도와 배치 기준은 `backend/docs/conventions/modules.md`의 "앱 모듈 경계 규칙" 절이다. 이 문서는 요약만 둔다.

## 무엇이 여기 사는가

- admin 전용 `@Service`/`@Component` 빈 — 유스케이스당 서비스 1개(`{도메인}{동작}Service`/`{도메인}{관점}QueryService`, 예: `notice/service/NoticeUpdateService`·`notice/service/NoticeManagementListQueryService`)와 admin만 쓰는 도메인 서비스. `{도메인}CommandService`/`{도메인}QueryService` 쌍은 없다(규칙 정본은 `backend/docs/conventions/ports-cqrs.md`의 "application 서비스 CQRS 분리 규칙" 절, 경위는 [결정 0043](../application-core/AGENTS.md#decision-0043))
- UseCase 인터페이스와 Command record(`<ctx>/port/in/`)
- 주문 상태 변경 `order/service/OrderManagementStatusChangeService`는 `CANCELLED`를 결제 취소 UseCase `payment/service/PaymentManagementCancelService`(코어 `PaymentCancellationProcessor#cancelByAdmin`에 위임)로, 그 밖의 상태를 `order/service/OrderManagementStatusTransitionService`로 보낸다. 이 서비스는 `CONFIRMED` 요청에서 결제를 먼저 잠가(`PaymentLoadPort#findByOrderIdForUpdate`) 결제가 `COMPLETED`가 아니면 409 `ORDER_CONFIRM_PAYMENT_NOT_COMPLETED`로 거절한다([결정 0106](../../docs/domain/order.md#decision-0106)). 앞의 둘은 PG 왕복을 감싸므로 `@Transactional`을 달지 않는다(규칙 정본은 `backend/application-core/AGENTS.md`의 "PG·외부 왕복은 트랜잭션 밖에 둔다" 절, 도메인 규칙은 `docs/domain/order.md`의 관리자 주문 관리 절).
- admin 전용 SPI 포트는 현재 없다. 읽기 계약을 포함한 `port.out` 계약은 전부 코어에 있다.
- 자바 패키지는 코어와 같은 `com.tastyhouse.application.<ctx>..`다(split package). 클래스를 코어와 이 모듈 사이로 옮겨도 import는 바뀌지 않는다.

## 의존

- `api project(':application-core')` — 코어(공유 도메인 서비스·`port.out` 계약·리스너·`shared/**`)를 이 모듈의 소비자에게 함께 노출한다.
- `implementation project(':domain')`, `implementation project(':security-core')`, 그리고 `spring-security-core`·`spring-web`·`jackson-databind`·`spring-tx`.
- **이 모듈을 의존하는 쪽**: `admin-api`(`implementation`)뿐이다.
- **다른 앱 모듈(`web`·`ceo`·`batch-application`)을 의존하지 않는다.** 앱 간 수평 의존을 컴파일러가 막는 것이 이 모듈이 존재하는 이유다.

## 규칙

- **`@Configuration`과 도메인 이벤트 리스너(`@TransactionalEventListener`)를 여기 두지 않는다** — 코어에만 둔다(`backend/application-core/src/test/java/com/tastyhouse/application/architecture/LayerRulesTest.java` → `listenersAndConfigsShouldResideInCore`). 리스너가 앱 모듈에 있으면 다른 앱이 같은 이벤트를 발행할 때 후속 처리가 조용히 사라진다.
- **빈이면 `@Service`/`@Component`를 단다.** 앱 마커는 없다.
- **유스케이스 하나 = 포트 하나 = 서비스 하나다.** 포트(`<ctx>/port/in/*UseCase`)는 추상 메서드 1개, 서비스는 그 포트 1개만 구현하고 이름은 포트명의 `UseCase`→`Service`, 생성자를 뺀 public 메서드는 1개다. 가드는 코어 `backend/application-core/src/test/java/com/tastyhouse/application/architecture/LayerRulesTest.java`의 `useCaseServicesShouldImplementExactlyOneUseCase`·`useCasesShouldDeclareSingleOperation`·`useCaseServiceNameShouldMatchPort`·`useCaseServicesShouldHaveSinglePublicOperation`이고, 명령/조회 판별은 testFixtures `UseCaseServices`(구현 포트명이 `QueryUseCase`로 끝나면 조회)다. 근거는 `backend/application-core/AGENTS.md`의 봉인·가드 목록 "유스케이스 서비스 1:1 규칙 4종" 항목이다. 여러 연산이 함께 쓰는 로딩·검증은 같은 패키지의 `{도메인}Management{명사}Reader`/`Validator`(`@Component`)로 뺀다 — 이 협력 빈은 `ServiceContextBoundaryTest`의 검사 대상이 된다.
- **이 모듈 전용 에러코드는 `AdminErrorCode`(`backend/admin-application/src/main/java/com/tastyhouse/application/shared/exception/AdminErrorCode.java`)에 둔다; 두 번째 앱이 쓰면 코어 `ApplicationErrorCode`로 올린다.** 예외는 `ApplicationException(AdminErrorCode.X)`로 던진다. 규칙 정본은 `backend/application-core/AGENTS.md`의 봉인·가드 목록 "에러 카탈로그 가드" 항목이다.
- **두 번째 앱이 쓰게 되면 코어로 옮긴다.** 이 모듈에는 admin 하나만 쓰는 것만 둔다.
- **앱 전용 SPI 포트가 생기면 이 모듈이 소유한다** — 그 포트의 구현(벤더)이 admin에만 조립될 때다. 코어에 두면 다른 앱의 코어 빈이 주입해도 컴파일이 통과해 기동 시점에야 실패한다.
- **이 모듈에는 앱 소속 표식 리소스가 없다.** `admin-api`의 스캔(`ApplicationLayerScanConfig`)은 필터 없이 `com.tastyhouse.application`을 훑으므로, 클래스패스에 다른 앱 모듈이 섞이면 그 앱의 빈이 전부 뜬다("클래스패스 존재 = 활성화"). `admin-api`의 `ApplicationModuleClasspathTest`가 `com.tastyhouse.application` 클래스의 출처 모듈 집합이 `{application, admin-application}`인지를 `ModuleOrigin`으로 판정해 그 사고를 막는다. 과거에는 `src/main/resources/META-INF/tastyhouse/application-module.properties`(`app=admin`) 표식으로 판정했으나 삭제했다.
- 아키텍처 테스트(ArchUnit)는 이 모듈이 아니라 코어 `application`의 테스트에 있다. 코어가 `testImplementation project(':admin-application')`로 이 모듈을 본다.
- 공유 테스트 더블은 코어 testFixtures의 `com.tastyhouse.testsupport.<ctx>..`에 있다(`testImplementation(testFixtures(project(':application-core')))`).
- **UseCase 구현 서비스·협력 서비스(`..service..`의 모든 class)·리스너는 package-private이다**(`public` 금지 — 다른 패키지가 import해야 하는 협력 서비스만 예외로 허용 목록 `PUBLIC_BY_NECESSITY`에 등재). 가드는 코어 `backend/application-core/src/test/java/com/tastyhouse/application/architecture/LayerRulesTest.java`의 `useCaseImplementationsShouldNotBePublic`·`serviceClassesShouldNotBePublic`·`publicByNecessityShouldStillBePublic`·`listenersAndConfigsShouldNotBePublic`이고, 정본은 `backend/application-core/AGENTS.md`의 봉인·가드 목록 "UseCase 구현 서비스·리스너·설정에 `public`을 붙이지 않는다" 항목이다.
