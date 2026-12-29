# backend 컨벤션 — 포트·CQRS·유스케이스

> 다루는 범위: 아웃바운드 포트·어댑터 네이밍, 읽기 계약 소유, 조회 포트 분할, write 포트 잔류, 인바운드 포트 ArchUnit, CQRS 서비스 분리, 앱 간 한정어.
> 이 문서는 [`backend/CLAUDE.md`](../../CLAUDE.md)의 라우팅 표에서 연결되는 상세판입니다. 다른 주제의 규칙은 같은 폴더의 다른 문서에 있습니다.

## 아웃바운드 포트·어댑터 네이밍 규칙 (`LoadPort`·`SavePort` ↔ `PersistenceAdapter`, `QueryPort` ↔ `QueryAdapter`)

**아웃바운드 포트와 그 구현은 이름 짝으로 대응합니다.** 헥사고날 원칙에 따라 포트는 **목적**(조회·변경)으로, 어댑터는 **역할**로 이름을 짓습니다. 대칭 규칙은 **어댑터 `{Ctx}PersistenceAdapter`가 그 컨텍스트의 Load·Save 포트(`{Ctx}LoadPort`·`{Ctx}SavePort`)를 구현한다**입니다(`QueryPort` ↔ `QueryAdapter`는 1:1). 개수 규칙이 아니라 이름 짝 규칙이라, 어댑터 1개가 포트 N개를 구현합니다(어댑터 1 : 포트 N — `infrastructure/jpa/AGENTS.md`의 [`<ctx>/query/` 절](../../infrastructure/jpa/AGENTS.md#ctxquery--read-어댑터-cqrs-query-측-개정됨--읽기-경로-포트화) "DAO 1개 : 포트 N개" 항목도 같은 원리).

`Impl`·`Dao` 같은 이름(`XxxRepositoryImpl`·`XxxQueryDao`)은 이 클래스가 어떤 포트를 구현하는지 말하지 않고, 인바운드(`adapter/in/web`)나 읽기 포트(`XxxQueryPort`)와 어휘가 갈리므로 쓰지 않습니다. 쓰기 포트를 조회(`LoadPort`)와 변경(`SavePort`)으로 나누는 이유는, 한 포트에 조회와 변경이 섞이면 서비스가 쓰지 않는 메서드까지 의존하고 가드가 "이 서비스는 읽기만 한다"를 표현할 수 없기 때문입니다.

| 역할 | 위치 | 이름 (예) |
|---|---|---|
| 쓰기 포트 (조회) | `application/<ctx>/port/out/write/` | `BannerLoadPort` — 상태를 바꾸지 않는 조회 |
| 쓰기 포트 (변경) | 같은 위치 | `BannerSavePort` — 상태를 바꾸는 모든 것 |
| 쓰기 포트 (한쪽만 필요한 것) | 같은 위치 | 쓰기만이면 `SavePort`만, 읽기만이면 `LoadPort`만 |
| 예외 포트 | 같은 위치 | `ShopDeliveryTipRegionLoadPort` (구현 어댑터는 `ShopDeliveryTipPersistenceAdapter` — 대칭 규칙의 예외) |
| 영속 어댑터 | `infrastructure/jpa/<ctx>/persistence/` | `BannerPersistenceAdapter implements BannerLoadPort, BannerSavePort` |
| 기술 공존 어댑터 | jpa·mybatis | notice의 `NoticeJpaPersistenceAdapter`·`NoticeMyBatisPersistenceAdapter`(둘 다 `implements NoticeLoadPort, NoticeSavePort`, JPA 쪽만 `@Primary`) |
| 서비스 필드 | `application` 서비스 | 실제로 호출하는 쪽만 주입: `bannerLoadPort`·`bannerSavePort` (예: `BannerCreateService`는 Save만, `BannerUpdateService`·`BannerDeleteService`는 둘 다) |
| 데코레이터 | `application/shared` | `CachingProhibitedWordLoadPort implements ProhibitedWordLoadPort` |
| 테스트 더블 | 각 모듈 `src/test` | 두 포트를 구현하면 `FakeXxxPersistence`(접미어 `Port` 없음, 한 객체를 두 생성자 인자에 넘김), 한 포트만이면 `FakeXxxLoadPort`/`FakeXxxSavePort` |
| 읽기 포트 | `application/<ctx>/port/out/` | `BannerQueryPort` |
| 조회 어댑터 | `infrastructure/jpa/<ctx>/query/` | `BannerQueryAdapter` |
| 그 밖의 포트 구현 | 각 모듈 | `XxxAdapter` (예: `ProductReviewStatisticsAdapter` implements `ProductReviewStatisticsPort`) |
| Spring Data 인터페이스 | `infrastructure/jpa/<ctx>/persistence/` | `NoticeJpaRepository` |

- **메서드 분류 — 접두어로 어느 포트인지 결정합니다.** 가드가 접두어를 검사하므로 이름이 곧 분류입니다.

  | 포트 | 허용 메서드 접두어 | 의미 |
  |---|---|---|
  | `{Ctx}LoadPort` | `find`·`exists`·`count`·`filter`·`load` | 상태를 바꾸지 않는 조회. `load`는 짝 `find`에 위임하는 default 메서드만(아래 [필수 조회 규칙](#필수-조회-규칙-loadport의-default-load가-404-번역을-소유한다)) |
  | `{Ctx}SavePort` | `save`·`delete`·`sync`·`bulk`·`expire` | 상태를 바꾸는 모든 것 |

  (실제로 쓰는 접두어만 허용한다 — `get`·`update` 같은 것을 미리 열어 두면 `getOrCreate…`처럼 상태를 바꾸는 메서드가 LoadPort에 들어와도 통과한다. 새 접두어가 필요해지면 그때 상수와 이 표를 함께 늘린다)

- **`Save`는 삭제를 포함합니다(사용자 결정).** 이름이 Save여도 `delete`·`remove`는 `SavePort`에 둡니다 — "저장소 상태를 바꾸는 쪽"이라는 뜻이지 insert/update만이라는 뜻이 아닙니다. `DeletePort`를 따로 만들지 않습니다. 새 메서드가 위 두 접두어 목록에 없으면 가드가 실패하므로, 접두어를 맞춰 짓거나 의도적으로 목록을 넓힙니다(`LOAD_PREFIXES`·`SAVE_PREFIXES`).
- **LoadPort 조회 이름에는 숨은 필터를 드러냅니다.** 메서드 이름만 보고 필터 여부를 알 수 있어야 합니다. 같은 `findById`가 어떤 포트에서는 PK 조회이고 어떤 포트에서는 `deleted = false` 조회이면, 호출부가 이름만 보고 잘못 고를 수 있기 때문입니다.

  | 수식어 | 뜻 | 예 |
  |---|---|---|
  | (없음) | 필터 없는 조회 | `findById` = 순수 PK 조회 |
  | `Active` | 살아 있는 행만(`deleted = false`, 또는 행정동 `active = true`) | `findActiveById`·`existsActiveByShopIdAndName` |
  | `Visible` | 노출되는 행만. Visible이면 Active이기도 하므로 `Active`를 겹쳐 쓰지 않습니다 | `countVisibleByShopId`·`findVisibleById` |
  | `IncludingDeleted` | 소프트 삭제 엔티티에서 삭제된 행까지 일부러 읽습니다 | `ProductLoadPort#findByIdIncludingDeleted`·`OrderLoadPort#findByIdIncludingDeleted` |

  - **소프트 삭제 엔티티(`deleted` 컬럼 보유)를 읽는 어댑터는 수식어 없는 `findById`를 공개하지 않습니다.** `Active` 또는 `IncludingDeleted`를 붙입니다.
  - 도메인 용어가 이미 조건을 담고 있는 이름(`Pending`·`Expirable`·`Blocking`·`Exposed`·`Representative`)과, 상태를 파라미터로 받는 메서드는 그대로 둡니다.
  - 가드: `backend/infrastructure/jpa/src/test/java/com/tastyhouse/infrastructure/jpa/architecture/LoadMethodNamingConventionTest.java`. 근거와 대상 목록은 `infrastructure/jpa/AGENTS.md`의 "쓰기 어댑터 조회 이름은 숨은 필터를 드러낸다" 항목에 있습니다.
  - 조회 어댑터(`*QueryAdapter`)는 대상이 아닙니다(화면용 조회).
- **예외 — 같은 포트를 여러 기술 모듈이 구현할 때는 기술 한정어를 붙입니다.** 이름 짝 규칙(`{Ctx}PersistenceAdapter`)은 구현이 하나일 때의 규칙입니다. 구현이 둘이면 이름만으로 어느 기술인지 구분해야 하므로 `{Ctx}{기술}PersistenceAdapter`로 짓고, 도메인 변환기도 `{Ctx}JpaMapper`(엔티티 ↔ 도메인)·`{Ctx}RowMapper`(MyBatis 행 ↔ 도메인)로 나눕니다. `{Ctx}MyBatisMapper`는 MyBatis SQL 인터페이스 이름이라 변환기에 쓰지 않습니다.

  **조회 어댑터도 같습니다.** 같은 조회 포트를 두 기술이 구현하면 조회 어댑터는 `{Ctx}{기술}QueryAdapter`로 짓습니다. MyBatis 조회 SQL 인터페이스는 `{Ctx}QueryMyBatisMapper`입니다 — 어댑터(`{Ctx}MyBatisQueryAdapter`)와 어순이 다른 이유는 `MyBatisMapper` 접미어를 유지해 도메인 변환기 `…Mapper`와 한눈에 구분하기 위해서입니다.

  | 항목 | 구현 1개 (기본형) | JPA·MyBatis 공존 — 현행 예: notice |
  |---|---|---|
  | JPA 쓰기 어댑터 | `NoticePersistenceAdapter` | `NoticeJpaPersistenceAdapter` (`infrastructure:jpa`, `@Primary`) — `implements NoticeLoadPort, NoticeSavePort` |
  | MyBatis 쓰기 어댑터 | — | `NoticeMyBatisPersistenceAdapter` (`infrastructure:mybatis`) — `implements NoticeLoadPort, NoticeSavePort` |
  | 도메인 변환기 | `NoticeMapper` | `NoticeJpaMapper` / `NoticeRowMapper` |
  | MyBatis 쓰기 SQL 인터페이스 | — | `NoticeMyBatisMapper` |
  | JPA 조회 어댑터 | `NoticeQueryAdapter` | `NoticeJpaQueryAdapter` (`infrastructure:jpa`, `@Primary`) — `implements NoticeQueryPort, NoticeManagementQueryPort` |
  | MyBatis 조회 어댑터 | — | `NoticeMyBatisQueryAdapter` (`infrastructure:mybatis`) — 같은 두 포트 구현 |
  | MyBatis 조회 SQL 인터페이스 | — | `NoticeQueryMyBatisMapper` |

  구현이 하나뿐인 나머지 영속 어댑터는 `{Ctx}PersistenceAdapter`·`{Ctx}QueryAdapter`를 그대로 씁니다(기준 예: `BannerPersistenceAdapter`·`BannerMapper`). 공존이 끝나 구현이 하나로 돌아오면 한정어도 뗍니다.
- **변수·필드·파라미터명도 타입을 따릅니다.**
  - `BannerLoadPort bannerLoadPort`·`BannerSavePort bannerSavePort`로 씁니다. **서비스는 실제로 호출하는 포트만 주입합니다**(Save만 호출하면 Load는 주입하지 않는다).
  - 축약형은 접미어만 바꿉니다: `ProductOptionLoadPort optionLoadPort`.
  - 조회 어댑터를 직접 주입하는 드문 경우(어댑터끼리의 협력)에도 `ShopDeliveryTipQueryAdapter shopDeliveryTipQueryAdapter`처럼 씁니다.
  - **인바운드 포트(UseCase)도 같습니다**: `MemberLoginUseCase memberLoginUseCase`처럼 필드명이 `UseCase`로 끝나야 합니다(`memberLoginService` 금지). 5개 모듈(application·web·admin·ceo·batch)의 `LayerRulesTest#useCaseFieldsShouldBeNamedUseCase`가 필드명을 강제합니다. 생성자 파라미터명은 리네임할 때 함께 맞춥니다.
- **포트를 감싸는 데코레이터**는 `CachingXxx implements Xxx` 패턴을 유지합니다: `CachingProhibitedWordLoadPort implements ProhibitedWordLoadPort`.
- **테스트 더블**: 한 객체가 두 포트를 구현하면 `FakeReviewLikePersistence`(접미어 `Port` 제거)로 짓고 같은 객체를 Load·Save 두 생성자 인자에 넘깁니다. 한 포트만 구현하면 `FakeReviewLikeLoadPort`·`FakeReviewLikeSavePort`처럼 포트 이름에 역할 접두·접미를 붙입니다(`StubProductLoadPort`, `RecordingShopChangeHistorySavePort`).
- **`Repository`라는 단어가 남는 곳은 셋뿐입니다.**
  1. Spring Data 인터페이스 `XxxJpaRepository`
  2. 예외 번역용 `@Repository` 애노테이션. 어댑터에 계속 붙입니다.
  3. **범위 밖 예외인 토큰 저장소**: `security-core`의 `RefreshTokenRepository`·`BlacklistRepository`·`SocialTempTokenRepository`와 `infrastructure:redis`의 `Redis*Repository`. 이들은 도메인 쓰기 포트가 아니라 보안 코어의 기술 포트이고 명명 관례도 `security-core/AGENTS.md`가 따로 소유하므로, 이 규칙의 대상이 아닙니다.
- **새 쓰기 포트·조회 어댑터를 만들 때 `…Repository`·`…RepositoryImpl`·`…QueryDao`·`…PersistencePort`를 쓰지 않습니다.**
  - 이름 접미어로 대상을 찾는 ArchUnit 규칙이 이 이름들을 기준으로 합니다. 다른 이름을 쓰면 규칙 대상에서 빠집니다.
  - `RuleAnchorTest#writePortsExist`는 `port.out.write`의 `*LoadPort`·`*SavePort` 인터페이스를 셉니다(하한 192).
  - `queryAdaptersShouldImplementQueryPorts`는 `*QueryAdapter`를 대상으로 합니다.
- **이미 사라진 클래스를 문서에서 가리킬 때**(`FollowRepositoryImpl`·`EmailVerificationRepositoryImpl` 등)는 실제로 존재했던 옛 이름을 그대로 씁니다 — 새 이름으로 바꾸면 존재한 적 없는 이름이 된다.
- **가드**:
  - `infrastructure/jpa`의 `LayerRulesTest#adaptersShouldNotUseRetiredSuffixes`: `*RepositoryImpl`·`*QueryDao` 금지
  - `application-core`의 `LayerRulesTest#writePortsShouldBeLoadOrSavePort`: `port.out.write`의 인터페이스는 `*LoadPort` 또는 `*SavePort`로 끝난다
  - `application-core`의 `LayerRulesTest#loadPortsShouldOnlyQuery`: `*LoadPort`의 메서드는 `LOAD_PREFIXES` 접두어만
  - `application-core`의 `LayerRulesTest#savePortsShouldOnlyMutate`: `*SavePort`의 메서드는 `SAVE_PREFIXES` 접두어만
  - 컨트롤러 가드 `controllersShouldNotDependOnPersistencePorts`(api 3모듈, 규칙 이름 유지)는 `port.out.write` 패키지의 `LoadPort`·`SavePort`를 막는다. 패키지 기반 규칙(`queryServicesShouldNotDependOnWritePorts` 등)도 함께 있다.

## 필수 조회 규칙 (`*LoadPort`의 default `load…`가 404 번역을 소유한다)

**반드시 있어야 하는 조회의 "없으면 404" 번역은 서비스가 아니라 `*LoadPort`의 default 메서드 `load…`가 소유합니다.** 번역을 서비스마다 private 헬퍼로 만들면 같은 일을 하는 헬퍼의 이름과 에러코드·예외 타입이 파일마다 갈라집니다. 이름이 갈라지는 것은 취향 문제가 아닙니다 — `ContendedStateLockRulesTest`가 이름 끝의 `ForUpdate`로 잠금을 인식하기 때문입니다.

```java
Optional<BugReport> findByIdForUpdate(BugReportId bugReportId);

default BugReport loadByIdForUpdate(BugReportId bugReportId) {
    return findByIdForUpdate(bugReportId)
        .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.BUG_REPORT_NOT_FOUND));
}
```

1. **`find{Y}`가 `Optional<T>`를 돌려주고 아래 판정 기준을 만족하면, 같은 포트에 같은 파라미터의 `default T load{Y}`를 둡니다.** 본문은 `find{Y}(...).orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.{T}_NOT_FOUND))` 한 문장뿐입니다. 어댑터는 이 메서드를 구현하지 않습니다.
2. **이름은 `find`를 `load`로 바꾼 것입니다.** `ForUpdate`는 맨 끝에 남습니다(`findByIdForUpdate` → `loadByIdForUpdate`).
3. **서비스는 반드시 있어야 하는 조회에 `load…`를 부릅니다.** `find…`는 없음을 업무적으로 다르게 처리할 때(없으면 새로 만들기, 유스케이스 고유 코드, 인증·인가 판정)만 씁니다. 예: `backend/application-core/src/main/java/com/tastyhouse/application/shop/service/ShopOrderNoticeService.java`의 `hide`·`unhide`는 `loadByShopIdForUpdate`를, 없으면 만드는 `upsert`는 `findByShopIdForUpdate`를 부릅니다.
4. **서비스에 "포트 조회를 감싸 404를 던지는" private 헬퍼를 두지 않습니다.** 소유권 검사처럼 다른 로직이 있는 헬퍼는 `load…`로 이름 짓고, 잠그면 맨 끝에 `ForUpdate`를 둡니다.

**판정 기준 — 어떤 포트 메서드에 `load…`를 만드는가.** 그 메서드를 부르고 `orElseThrow`로 번역하는 모든 호출처를 모아 판정합니다.

| 판정 | 조건 | 처리 |
|---|---|---|
| 전체 이관 | 모든 호출처가 같은 코드로 번역하고, 그 코드가 ① 상태 404 ② 이름이 `*_NOT_FOUND` ③ 다른 유스케이스의 접두가 아니며(`ProductLoadPort` 호출처의 `ORDER_PRODUCT_NOT_FOUND`는 "주문 대상 상품"이라 해당) ④ 조회 키가 로그인 식별자(username)가 아니다 | `load{Y}`를 만들고 모든 호출처를 교체 |
| 부분 이관 | 호출처마다 코드가 다르지만 그중 ①~④를 만족하는 애그리거트 고유 코드가 있다 | 그 코드로 `load{Y}`를 만들고 그 코드를 쓰는 호출처만 교체. 유스케이스 고유 코드를 쓰는 호출처는 `find…`를 유지 |
| 제외 | ①~④를 모두 만족하는 코드가 없다(인증 실패·인가 거부·불일치·미승인, 로그인 식별자 조회) | `load…`를 만들지 않는다. 아이디 조회를 404로 만들면 계정 존재 여부가 드러난다 |
| 대상 아님 | `*QueryPort` 조회, Spring Security의 `UsernameNotFoundException`, 포트가 아닌 `Optional` | 손대지 않는다 |

- **`*QueryPort`에는 `load…`를 두지 않습니다.** `ResourceNotFoundException`이 받는 `ApplicationErrorCodeSpec`은 domain의 `ErrorCodeSpec`을 상속하므로, 읽기 계약에 두면 조회 DAO가 domain을 알게 됩니다(`LayerRulesTest#readContractsShouldBeFrameworkFree`). 조회 서비스는 호출처에서 `orElseThrow`를 씁니다.
- **`load…`가 던지는 코드는 앱 하나만 쓰더라도 `ApplicationErrorCode`가 소유합니다** → [예외·에러코드 소유 규칙](errors.md#예외에러코드-소유-규칙-errorcodespec-공통-계약--businessexception-단일-계층)
- **서비스 테스트에서 포트를 Mockito로 mock하면 default 메서드도 가로채져 `null`을 돌려줍니다.** 스텁과 `never()` 단언을 서비스가 실제로 부르는 `load…`에 겁니다. `find…`에 남은 `never()` 단언은 무엇을 해도 통과합니다.
- **가드** (모두 `application-core` 테스트. 상세는 `backend/application-core/AGENTS.md`의 "봉인·가드 목록"):
  - `LoadPortRequiredLookupRulesTest`: `load…`는 짝 `find…`에 위임하고 `ResourceNotFoundException`을 던지는 default 메서드다. `*LoadPort`의 default 메서드는 `load…`뿐이다
  - `LookupHelperNamingRulesTest`: `ForUpdate`는 이름의 맨 끝, 도메인 객체를 바로 돌려주는 비공개 `find…` 헬퍼 금지. 아직 옮기지 않은 헬퍼는 봉인 목록에 있고 새로 추가하지 않는다
  - `MovedErrorCodeOwnershipRulesTest`: 앱 카탈로그에서 core로 옮긴 코드는 포트 default와 원래 앱 모듈만 쓴다
  - `LayerRulesTest#writePortsShouldOnlyDependOnDomainAndPortOut`: 쓰기 포트가 아는 예외는 `ResourceNotFoundException`·`ApplicationErrorCode` 2개뿐이다
  - 계약 테스트 `LoadPortRequiredLookupContractTest`: `load…`마다 번역 코드를 표 한 줄로 고정한다. 새 `load…`를 만들면 한 줄을 추가한다
- 결정 근거와 기각한 안은 [결정 0118](../../AGENTS.md#decision-0118)에 있습니다.

## 영속 포트 기술 중립 규칙 (포트는 JPA·MyBatis 어느 쪽으로도 구현될 수 있어야 한다)

**아웃바운드 포트 전체(`application/<ctx>/port/out/` — 쓰기 포트 `port/out/write/`와 조회 포트 `{Ctx}QueryPort` 모두)와 그것을 쓰는 application 코드는 영속 기술의 어휘·타입·예외를 모른다.** 포트 계약은 "무엇을 저장·조회하는가"만 말하고, "JPA로 하는가 MyBatis로 하는가"는 영속 어댑터 모듈(`infrastructure:jpa`·`infrastructure:mybatis`) 안에만 둔다. 그래야 어댑터를 바꿀 때 포트와 서비스가 한 줄도 바뀌지 않는다 — notice는 쓰기 포트와 조회 포트(`NoticeQueryPort`·`NoticeManagementQueryPort`) 모두 JPA·MyBatis 두 구현을 가지며, notice 서비스 6개(web `NoticeListQueryService`, admin `NoticeCreateService`·`NoticeUpdateService`·`NoticeDeleteService`·`NoticeManagementListQueryService`·`NoticeManagementDetailQueryService`)는 어느 구현이 주입되든 같은 코드다.

- **포트 이름·시그니처에 영속 기술 어휘를 쓰지 않는다** — flush·persist·merge·detach·entity·session·mapper. 즉시 기록이 필요하면 `saveImmediately`처럼 의도를 쓴다(예: `ReservationSlotSavePort#saveImmediately` — "지금 기록해 충돌을 메서드 안에서 드러낸다". 구현은 `save` + `slotJpaRepository.flush()`).
- **영속 기술의 예외는 어댑터가 `application/shared/port/out/`의 포트 예외로 번역한다** — 낙관적 락은 `OptimisticLockConflictException`, 유니크 충돌은 `UniqueConstraintConflictException`(예: `ReservationCreateService`는 `DataIntegrityViolationException`이 아니라 어댑터가 번역한 `UniqueConstraintConflictException`을 catch한다). 새 경합 유형이 생기면 같은 자리에 포트 예외를 추가한다. 번역은 커밋 전에 그 예외가 메서드 안에서 터지는 지점(즉시 기록 메서드)에서만 가능하다 — 커밋 시점 예외는 어댑터가 잡을 수 없다.
  - **가드**: application `LayerRulesTest#applicationShouldNotDependOnPersistenceTechnology` — application 5모듈은 `org.springframework.dao..`·`org.springframework.orm..`·`org.springframework.data..`·`jakarta.persistence..`·`org.apache.ibatis..`·`org.mybatis..`에 의존하지 않는다(`shouldNotDependOnQuerydsl`이 `com.querydsl..`을 막는다). **catch 절의 예외 타입은 ArchUnit 의존 그래프에 잡히지 않으므로**(반증 probe로 확인 — `catch (DataIntegrityViolationException e)`만 있고 `e`를 쓰지 않으면 규칙이 통과했다) 같은 테스트가 `getTryCatchBlocks()`의 잡는 타입을 따로 검사한다.
- **같은 포트를 여러 기술 구현이 구현하면 두 구현 모두 포트를 `implements`하고, 쓰는 쪽에만 `@Primary`를 붙인다** — 조건 애노테이션·설정 키 없이 두 구현이 모두 빈으로 뜨고, 단일 주입(`NoticeLoadPort noticeLoadPort`·`NoticeQueryPort noticeQueryPort`)은 `@Primary` 구현으로 해석된다. 전환은 `@Primary` 한 줄을 다른 구현으로 옮기고 재빌드하는 것이다. 선례: notice — 쓰기 `infrastructure/jpa/src/main/java/com/tastyhouse/infrastructure/jpa/notice/persistence/NoticeJpaPersistenceAdapter.java`·조회 `.../jpa/notice/query/NoticeJpaQueryAdapter.java`에 `@Primary`, `infrastructure/mybatis/src/main/java/com/tastyhouse/infrastructure/mybatis/notice/persistence/NoticeMyBatisPersistenceAdapter.java`·`.../mybatis/notice/query/NoticeMyBatisQueryAdapter.java`는 없음. 조회 포트도 이 규칙을 그대로 따른다.
  - **왜 `@Primary`인가 (provider 설정 키를 쓰지 않는다)**: 컨텍스트마다 설정 키·메타데이터·조건 애노테이션 2개·조건 테스트 2개를 반복하는 비용이 기술 공존의 이점보다 크다. 두 구현이 모두 포트를 `implements`하므로 포트 시그니처가 바뀌면 비활성 구현도 컴파일 에러로 드러나 썩지 않는다. 대신 **런타임 전환(설정만 바꿔 재기동)은 불가능하다** — 런타임 전환 요구가 없다고 보고 감수했다. `@ConditionalOnBean`류는 쓰지 않는다(위 모듈 등록 컨벤션)([결정 0052](../../infrastructure/persistence/AGENTS.md#decision-0052)).
  - **같은 포트 안에서 메서드별로 기술을 섞지 않는다** — 예: `findById`는 MyBatis, `save`는 JPA. 섞으면 JPA가 UPDATE를 커밋 직전까지 미루는 동안(쓰기 지연) 같은 트랜잭션의 MyBatis 재조회가 DB의 옛 값을 보고, JPA의 load-copy-save가 MyBatis 조회와 별개로 다시 SELECT해 조회가 이중이 된다. 정말 섞어야 하면 그 컨텍스트만 포트별 클래스(`XxxJpaLoadAdapter`·`XxxMyBatisSaveAdapter`처럼 포트 하나에 구현 하나)로 분리하고, 포트마다 `@Primary`를 따로 정한다.
  - **`@Primary`는 단일 주입에만 적용된다** — `List<NoticeLoadPort>`·`ObjectProvider#stream()`처럼 여러 빈을 모으는 주입에는 두 구현이 모두 들어간다. 현재 그런 주입은 0건이다. 새로 만들 때는 이 점을 감안한다.
  - **가드**: `admin-api/src/test/java/com/tastyhouse/adminapi/architecture/PersistencePrimaryRulesTest.java`의 `eachSharedOutboundPortHasExactlyOnePrimaryImplementation` — `com.tastyhouse.infrastructure`의 `@Repository` 구현을 application `port.out` 인터페이스(쓰기·조회 모두)별로 모아, 구현이 2개 이상인 포트는 `@Primary`가 정확히 1개인지 검사한다(anchor: 공존 포트가 1개 이상이어야 공허 통과하지 않는다. 지금 공존 포트는 `NoticeLoadPort`·`NoticeSavePort`·`NoticeQueryPort`·`NoticeManagementQueryPort` 4개. 한계: `@Repository`가 아닌 구현(`@Component` 등)은 수집 대상 밖). ArchUnit은 그 앱의 테스트 클래스패스만 읽으므로 JPA·MyBatis가 함께 실리는 web·admin 어디에 둬도 결과가 같다(ceo·batch에 두면 0건) — 그래서 admin-api 한 곳에만 둔다. 모듈 단위로는 jpa의 `NoticeJpaPersistenceAdapterRegistrationTest`·`NoticeJpaQueryAdapterRegistrationTest`(다른 구현이 있어도 JPA로 주입 — `winsOverNonPrimaryImplementation`)와 mybatis의 `NoticeMyBatisPersistenceAdapterRegistrationTest`·`NoticeMyBatisQueryAdapterRegistrationTest`(조건 없이 등록·두 포트 구현, `@Primary` 다른 구현이 있으면 그쪽이 주입 — `yieldsToPrimaryImplementation`)가 지킨다.
- **`save(domain)`의 "id가 null이면 insert, 아니면 update" 계약은 기술 중립이다** — JPA는 load-copy-save로, MyBatis는 `INSERT`(`useGeneratedKeys`)/`UPDATE`(영향 행 0이면 `IllegalStateException`)로 구현한다. 서비스의 명시적 save 규칙도 그대로다.

## 소셜 로그인 SPI 규칙 (`application`의 `auth.port.out`)

**소셜 로그인은 `application` 모듈이 소유한 SPI(`com.tastyhouse.application.auth.port.out`)를 통해서만 사용합니다.** web-api는 제공자별 패키지(`com.tastyhouse.infrastructure.kakao.oauth..` 등)의 wire DTO·클라이언트 구현을 직접 import하지 않습니다.

> **소유 위치**: SPI는 `web-application`의 `auth.port.out`이 소유하고, 어댑터가 자신이 구현하는 계약의 소유 모듈을 의존한다(adapter → port). 구현체는 벤더 4모듈 `infrastructure:{kakao,naver,apple,facebook}-oauth`의 `com.tastyhouse.infrastructure.{kakao,naver,apple,facebook}.oauth` 패키지 루트에 있고(`spi/`·`dto` 하위 패키지 없음 — wire DTO는 그것을 쓰는 Client와 같은 루트 패키지에 package-private), `infrastructure:oauth`는 코드 없는 조립 스타터다.

- **왜 domain이 아닌가**: domain의 출력 포트(`MailSenderPort`·`FileStoragePort` 등)는 전부 **도메인 서비스가** 불변식을 만족시키려고 호출하는 것들입니다. 소셜 OAuth는 호출부가 전부 web-api(표현 계층)이고 도메인 서비스가 쓰는 곳이 없어, domain에 두면 "아무 도메인 서비스도 호출하지 않는 포트"가 됩니다. 도메인에 대응 개념이 없는 공유 기술은 별도 모듈이 소유한다는 [모듈 경계 규칙](modules.md#모듈-경계-규칙-계층--앱-2차원--기술별-infrastructure)(security-module의 Redis JWT·rate limit 선례)에 따라 domain 밖에 둡니다. **그 자리는 호출부인 유스케이스가 있는 `application` 모듈이며**, 어댑터(벤더 4모듈 `infrastructure:{kakao,naver,apple,facebook}-oauth`)가 그것을 의존해 구현합니다.
- **2단 계약으로 제공자별 흐름 차이를 흡수**: `exchange(SocialAuthorization) → SocialCredential`(카카오·네이버·애플의 토큰 교환, 페이스북의 app_id 검증)과 `fetchProfile(SocialCredential) → SocialProfile`(카카오·네이버·페이스북의 userinfo 조회, 애플의 id_token 검증·추출). `state`는 네이버만 쓰며 나머지는 `null`입니다.
- **`SocialProfile`은 전 필드 `String`**: `gender`도 도메인 enum이 아니라 상수명 문자열(`"MALE"`/`"FEMALE"`/`null`)을 담습니다 — 외부 연동 타입이 도메인 타입을 보유하면 어댑터 → domain 역방향 결합이 됩니다. 도메인 enum 승격은 소비 측이 `MemberGender.from(String)`으로 수행합니다.
- **제공자별 관심사는 어댑터가 회수**: 페이스북 app_id 검증(`oauth.facebook.app-id` 설정값 포함)과 애플 id_token 검증 예외 번역(`APPLE_ID_TOKEN_INVALID`)은 서비스가 아니라 어댑터가 한다. 응답 계약은 `SOCIAL_OAUTH_FAILED`·`APPLE_ID_TOKEN_INVALID`다.
- **보존해야 하는 것**: 임시토큰 저장소는 `security-core`의 `SocialTempTokenRepository` 1개(provider 인자 `SocialTempTokenProvider`) + `infrastructure:redis`의 `RedisSocialTempTokenRepository` 1개다. 저장소가 하나여도 **key prefix**(`kakao_temp:` 등)와 제공자별 `*_TEMP_TOKEN_EXPIRED` 에러코드 4종(`WebErrorCode`)은 제공자별로 유지합니다 — prefix를 바꾸면 배포 시점에 진행 중인 임시토큰이 전부 무효화되고, 에러코드는 프론트가 분기할 수 있는 wire 계약입니다.
- **빈 주입**: 소비 측은 `@Qualifier`를 쓰지 않고 `SocialOAuthClientRouter`가 `List<SocialOAuthClientPort>`를 `provider()`로 고른다. 제공자별로 보존하는 차이(네이버 `state`, 페이스북 access token 입력·닉네임 자리에 이름 저장, provider별 만료 에러코드)는 `docs/tasks/social-login-router/backend.md`에 있다([결정 0050](../../infrastructure/oauth/AGENTS.md#decision-0050)).
- **ArchUnit으로 강제**: `web-api`의 `LayerRulesTest#shouldDependOnOauthSpiOnlyNotProviderPackages`가 제공자별 패키지(`com.tastyhouse.infrastructure.{kakao,naver,facebook,apple}.oauth..`) 의존을 금지합니다. 규칙은 제공자 패키지 4개를 FQN으로 열거하므로, **패키지가 바뀌면 목록을 함께 고쳐야 합니다** — 고치지 않으면 규칙이 존재하지 않는 패키지를 검사하며 조용히 통과합니다.

reference 구현: `web-application`의 `auth/port/out/`(`SocialOAuthClientPort`·`SocialProfile`·`SocialCredential`·`SocialAuthorization`·`SocialProvider`)와 이를 구현한 벤더 4모듈의 `KakaoOAuthClient`(`infrastructure:kakao-oauth`)·`NaverOAuthClient`(`naver-oauth`)·`FacebookOAuthClient`(`facebook-oauth`)·`AppleOAuthClient`(`apple-oauth`), 조립 스타터 `infrastructure:oauth`, 소비 측 `web-application`의 `auth/service/SocialOAuthClientRouter`·`SocialLoginService`.

## query DAO·QueryPort·Result DTO·SearchCondition 소유 규칙 (읽기 계약은 전부 `application-core`가 소유, 구현은 `infrastructure:jpa`)

**표현 목적 조회(read)의 계약(인터페이스 + 입출력 DTO)은 패키지 `com.tastyhouse.application.<ctx>.port.out`에 두고, 그 구현(QueryDSL DAO)은 `infrastructure:jpa`의 `<ctx>/query/` 패키지가 소유한다.** **읽기 계약은 전부 `application-core`의 `<ctx>/port/out`에 있다** — 소비 앱이 몇 개인지는 배치와 무관하므로 새 계약을 어디에 둘지 판정할 것이 없다. 제목의 `application`은 지금 `application-core`, `infrastructure:persistence`는 `infrastructure:jpa`다(다른 문서가 이 앵커를 링크해 제목을 남겨 두었다).

- **왜 인터페이스 경계인가**: 서비스가 DAO 구현 클래스를 직접 주입하면 application·api가 인프라 구현 상세를 컴파일 타임에 알아야 한다. infra가 구현해야 하는 인터페이스는 소비 측이 컴파일 타임에 봐야 하는데, infra → api 방향 의존은 만들 수 없다(`LayerRulesTest#shouldNotDependOnApiModules`).
- **왜 `domain`이 아닌가**: 표현용 투영(Result·SearchCondition)이 순수 도메인에 섞이면 `domain`이 "표현 투영의 쓰레기통"이 된다. `domain`에는 모델·VO·순수 계산기·정책만 둔다([결정 0015](../../application-core/AGENTS.md#decision-0015)).
- **왜 앱 모듈이 아닌가**: 읽기 계약을 `{앱}-application`에 두면 영속 어댑터가 앱 모듈을 의존하게 되어, 앱 모듈끼리 영속 모듈을 거쳐 서로를 보게 된다(위 [앱 모듈 경계 규칙](modules.md#앱-모듈-경계-규칙-앱-마커-제거--앱-소속은-gradle-모듈이-표현한다)). 코어 한 곳이 소유하므로 같은 모듈 안의 FQCN 중복은 컴파일 에러로 드러난다. application 5모듈은 같은 패키지를 나눠 쓰는 split package라 **모듈 간** FQCN 중복은 컴파일이 통과하고 클래스패스 순서로 한쪽이 조용히 가려지므로, `application-core`의 `SplitPackageUniquenessTest#classNamesShouldBeUniqueAcrossApplicationModules`가 5모듈 소스를 스캔해 잡는다.

- **패키지 구성 (계약 — 소유 모듈은 언제나 `application-core`)**: `com.tastyhouse.application.<ctx>.port.out`에 아래 셋을 둔다. Result record는 [record 파일 분리 규칙](code-style.md#record-파일-분리-규칙-중첩-record-선언-지양)대로 각각 독립 `.java` 파일이며, 접미어는 [결과 DTO 접미어 규칙](code-style.md#결과-dto-접미어-규칙-result로-통일-dto-금지)대로 `Result`다(`View`로 바꾸지 않는다).
  - `{Ctx}QueryPort` — 인터페이스(DAO당 1개, 48개+). 해당 `{Ctx}QueryAdapter`의 public 메서드를 전사한다.
  - `{용도}Result` — `public record`(`@QueryProjection` 없음 — 이 모듈은 QueryDSL을 모른다). DAO가 `Projections.constructor`로 투영한다.
  - `{도메인}SearchCondition` — 포트 메서드 파라미터인 동적 검색 조건 record. 정적 팩토리 `of(...)`로 조립하며([DTO 조립 규칙](code-style.md#dto-조립-규칙-new-직접-호출-지양)) 필드는 HTTP 경계에서 넘어온 원시타입(`String`/`Long`/`Boolean`)이다.
- **패키지 구성 (구현 — `infrastructure:jpa`)**: `com.tastyhouse.infrastructure.jpa.<ctx>.query`에는 이제 `{도메인}QueryAdapter`(`@Repository`, `{Ctx}QueryPort`를 **implements**) 하나만 둔다. Result·SearchCondition은 이 패키지에 두지 않는다.
- **도메인당 DAO 1개가 기본**: 소비 모듈이 여러 개(web-api·admin-api·ceo-api)여도 DAO를 모듈별로 쪼개지 않고 한 클래스에 **소비자별 메서드로 분리**한다. 같은 테이블을 읽는 QueryDSL 코드가 여러 파일로 흩어지면 인덱스·조인 전략을 한눈에 검토할 수 없기 때문이다.
- **메서드명에 admin 마커를 붙이지 않는다**: [admin 전용 네이밍 규칙](code-style.md#admin-전용-네이밍-규칙-메서드타입명에-admin-flavor-admin-접두접미중간어-금지)을 그대로 따라 순수 동작명을 쓴다. 소비자 구분은 이름이 아니라 **시그니처(파라미터 차이)와 동작 의미**로 하고, 비-admin 형제와 이름이 충돌할 때만 `ById`처럼 의미 있는 한정어를 붙인다(예: `findOrderDetail(memberId, orderId)` vs `findOrderDetailById(orderId)`). 노출 범위 차이는 `findAllNotices`(비노출 포함 전체) vs `findVisibleNotices`(노출분만)처럼 **동작 자체를 이름에 담아** 구별한다.
- **대형 도메인만 용도별 DAO 분리 허용**: 한 도메인의 조회가 너무 많아 DAO 하나가 비대해지면 용도별로 나눌 수 있다. 나눌 때도 접미어는 `QueryAdapter`로 유지하고 용도를 접두·중간어로 표현한다(예: `shop`의 `ShopQueryAdapter`/`ShopClassificationQueryAdapter`/`ShopMediaQueryAdapter`/`ShopSearchQueryAdapter`/`ShopChoiceQueryAdapter` — 앞의 셋은 가게별 설정·관리 조회를 하던 770줄 `ShopQueryAdapter`를 large-class-split 덩어리 02에서 함께 바뀌는 쿼리 묶음 3개로 다시 나눈 것이다). 분리 기준은 "소비 모듈"이 아니라 **조회 용도(검색 vs 상세 vs 서브 애그리거트)** 다. 여러 DAO로 나뉘어도 대응 `{Ctx}QueryPort`는 도메인 용도별로 함께 나뉜다(예: `ShopQueryPort`/`ShopClassificationQueryPort`/`ShopMediaQueryPort`/`ShopSearchQueryPort`/`ShopChoiceQueryPort`).
- **소비 모듈이 실제 쓰는 메서드·필드만 둔다**: 호출부가 실제로 존재하는 조회만 포트에 만든다. Result record의 필드도 소비하는 Response가 실제로 쓰는 것만 둔다 — 쓰이지 않는 조회·필드를 두면 그 순간부터 "누가 쓰는지 모르지만 지울 수도 없는" 코드가 되고, 불필요한 컬럼·조인이 쿼리에 남는다.
- **api 모듈에서의 사용법**: `{앱}-application`의 조회 서비스가 **`{Ctx}QueryPort` 인터페이스**를 주입해 쓰고(DAO 구현체를 직접 알지 않는다), 유스케이스는 `*Result`를 그대로 반환한다. **Result → Response 변환 주체는 api 모듈이다** — api 모듈의 Response record가 `from(Result)`로 조립하며, `{앱}-application`의 QueryService에는 매퍼가 없다([DTO 조립 규칙](code-style.md#dto-조립-규칙-new-직접-호출-지양)). 그 덕분에 api 모듈은 QueryDSL도 `com.tastyhouse.infrastructure..`도 알지 않는다(아래 [api 모듈 QueryDSL·infra 전면 금지 규칙](api-layer.md#api-모듈-querydslinfra-전면-금지-규칙-archunit-강제--챕터-04로-완료)).
- **DAO는 표현에 필요한 완성 형태로 투영한다**: Result는 소비 Service가 추가 조회나 파생 계산 없이 그대로 응답에 옮길 수 있는 값을 담는다. 대표 사례가 **파일 URL**로, DAO가 `uploaded_file`을 join한 뒤 `FileUrlResolver`로 표시용 URL까지 완성해 담는다(경로나 fileId를 넘겨 Service가 변환하게 하지 않는다). 이를 위해 DAO가 도메인 출력 포트(`FileStoragePort`)를 경유하는 `@Component`를 주입받는 것은 허용된다 — driven 어댑터가 도메인 포트를 쓰는 정상 형태이고 변환 자체가 순수 연산이라 쿼리를 늘리지 않는다. 상세는 [파일 URL 조립 위치 규칙](api-layer.md#파일-url-조립-위치-규칙-query-dao가-fileurlresolver로-완성) 참고.
- **`Projections.constructor`로 투영한다**: Result record는 QueryDSL을 모르는 모듈에 있어 `@QueryProjection`을 달 수 없다. DAO의 select 절은 `Projections.constructor(XxxResult.class, notice.id, notice.title, ...)` 형태로 조립한다. **`Projections.constructor`는 리플렉션으로 런타임에 생성자를 찾으므로**, Result record가 `public`이 아니거나 select 절 인자 개수·타입·순서가 생성자와 불일치하면 컴파일은 통과하고 **호출 시점에만 500**이 난다(`ShopRiderGuidePickupPresenceResult` 선례). 새로 쓰거나 고친 쿼리는 반드시 한 번 호출해 확인한다.
- **가드**: `QueryResultRecordVisibilityTest`(public record 강제)는 읽기 계약 패키지의 Result를 스캔 대상으로 삼는다. `ProjectionConstructorMatchingTest`(`infrastructure:jpa`)는 select 절 인자 개수가 대상 record의 public 생성자 파라미터 개수와 일치하는지 소스 스캔으로 검증해, `@QueryProjection`이 주던 컴파일 게이트를 대체한다.

reference 구현: `notice` 도메인 — `com.tastyhouse.application.notice.port.out`(`NoticeQueryPort`·`NoticeManagementQueryPort` + `NoticeManagementListItemResult`/`NoticeListItemResult`/`NoticeDetailResult`/`NoticeSearchCondition`), `infrastructure:jpa`의 `notice/query/NoticeJpaQueryAdapter`(같은 포트의 MyBatis 구현이 공존해 `Jpa` 한정어가 붙는다. `NoticeQueryPort`(web 노출분 `findVisibleNotices`)와 `NoticeManagementQueryPort`(비노출 포함 관리 목록 `findAllNotices`·`findDetailById`)를 함께 implements — 소비자별 계약을 포트로 나눈다), 소비 측은 admin-application `notice/service/NoticeManagementListQueryService`·`NoticeManagementDetailQueryService`, web-application `notice/service/NoticeListQueryService`. 용도별 DAO/포트 분리 사례: `shop`(`ShopQueryAdapter`/`ShopSearchQueryAdapter`/`ShopChoiceQueryAdapter`, 조회 수가 많아 검색·상세·`ShopChoice`로 나눈 대형 도메인).

## write 포트 잔류 판정 기준 (domain repository에 남길 조회의 경계)

> 제목의 "domain repository"는 write 포트, 즉 `application-core`의 `<ctx>/port/out/write/`에 있는 `XxxLoadPort`·`XxxSavePort`다(다른 문서가 링크해 제목을 남겨 두었다). `queryServicesShouldNotDependOnWritePorts`의 대상은 `com.tastyhouse.application..port.out.write..`이고, `RuleAnchorTest#writePortsExist`(하한 192, 대상 `*LoadPort`·`*SavePort`)가 규칙이 대상을 잃지 않게 지킨다.

**어떤 조회를 write 포트에 남기고 어떤 조회를 infra query DAO로 내릴지는 "그 조회가 불변식 검증·상태 전이에 필요한가"로 가른다.** 판정 질문 하나로 정리하면: **"이 조회가 없으면 불변식 검증이나 상태 전이가 불가능한가?"** — 그렇다면 write 포트에 남기고, 아니라면(= 화면에 보여주기 위한 조회라면) infra query DAO로 내린다. 이 기준이 없으면 리포지토리 인터페이스가 "도메인이 필요한 것"과 "화면이 필요한 것"을 함께 담게 되어, CQRS 분리가 이름만 남고 실제로는 read/write가 같은 포트에 다시 뒤섞인다.

| 구분 | 두는 위치 | 해당하는 것 |
|---|---|---|
| 도메인 모델·VO·원시값을 반환하고 command 경로/도메인 서비스 트랜잭션 안에서 소비 | **`application-core`의 `<ctx>/port/out/write/`** (write 포트) | `findById`, `save`, `delete`, `existsByX`(중복 방지 불변식), `findByNaturalKey`(자연키 단건 로드), 검증용 `countByX`, 락 획득 조회(`findByIdForUpdate` 등) |
| Result DTO·`PageResult<T>` 반환, 조인 투영, 목록/검색/페이징 | **`com.tastyhouse.application..port.out`의 `{Ctx}QueryPort` 계약** + **`infrastructure:jpa` `<ctx>/query/`** (query DAO 구현) | `findXxxPage`, `findAllXxx`, `searchXxx`, 상세 화면용 조인 투영 `findXxxDetail` |

- **반환 타입이 1차 신호다**: 도메인 모델(`Optional<Notice>`)·VO·`boolean`/`long` 같은 원시값을 반환하면 write 포트 후보이고, `XxxResult`·`PageResult<T>`를 반환하면 query DAO다. 도메인 모델을 반환하더라도 그것을 **화면에 뿌리기 위해** 로드하는 목록 조회는 query DAO로 내린다(도메인 모델 컬렉션을 표현 목적으로 로드하는 것은 불변식과 무관하다).
- **`existsByX`·`countByX`는 용도로 갈린다**: "이미 존재하면 생성 불가" 같은 **불변식 검증**이면 write 포트에 남기고(예: 같은 가게·같은 이미지 타입에 PENDING 요청이 2건 생기지 않게 막는 검사), 화면에 개수를 표시하려는 집계라면 query DAO로 내린다.
- **락 획득 조회는 반드시 write 포트**: 낙관적 락 `@Version` 검증·`saveImmediately`로 충돌을 커밋 전에 노출시키는 경로는 상태 전이의 일부이므로 write 포트에 남긴다([낙관적 락 재시도 배치 규칙](persistence.md#낙관적-락-재시도-배치-규칙-재시도-루프는-트랜잭션-경계-밖-별도-executor-빈) 참고).
- **양쪽에 같은 데이터를 읽는 메서드가 생기는 것을 허용한다**: write 포트의 `findById`(도메인 모델 로드)와 query DAO의 `findXxxDetail`(투영)이 같은 행을 읽어도 중복이 아니다 — 목적(불변식 vs 표현)과 반환 타입이 다르므로 통합하지 않는다.
- **호출부가 없는 write 포트 조회는 지운다**: 포트 메서드는 쓰는 쪽이 있어야 존재한다. 테스트 더블만 구현하는 메서드도 지우고, 테스트가 그 메서드로 단언하고 있었다면 fake의 `@Override`만 떼어 헬퍼로 남긴다.

### 간접 경로 판정 — 조회 유스케이스가 도메인 서비스를 거쳐 write 포트를 읽을 때

**`queryServicesShouldNotDependOnWritePorts`는 조회 유스케이스 서비스가 write 포트를 직접 주입하는 것만 막는다.** 조회 서비스가 공유 도메인 서비스나 `@Component` 협력 빈을 주입하고 그 빈이 write 포트를 읽으면 규칙에 걸리지 않는다. 이 경로를 허용할지는 **그 값이 도메인 계산·판정의 입력인가**로 가른다.

| 그 값이 | 판정 | 예 |
|---|---|---|
| 도메인 계산기·정책·판정 메서드의 입력이다 | **허용** — 명령 경로와 같은 계산을 같은 입력으로 해야 결과가 갈리지 않는다 | 영업상태·예약슬롯(`ShopOperatingStatusService`·`ScheduledOrderSlotService`), 미검증 가격 판정(`StorePriceVerificationService#findUnverifiedItems` — `ProductPrice#resolveUnverifiedReason`), 미읽음 피드백 창(`ProductFeedbackService#hasUnread`), 배달팁 계산(`ShopDeliveryTipViewQueryService` — 직접 주입 봉인 1건) |
| 계산 없이 목록·단건을 그대로 화면에 내보낸다 | **금지 — `{Ctx}QueryPort`로 읽는다** | ceo 상품 가격 목록(`ProductOwnerQueryPort#findPrices` → `ProductOwnerPriceView`)·노출 시간(`ProductOwnerQueryPort#findExposureHours`), ceo 가격 검수 최신 건(`StorePriceVerificationOwnerQueryPort#findLatestByShopId`), web 내 등급(`RankQueryPort#findLatestReviewCount`로 리뷰 수만 읽고 `MemberGrade` 계산은 조회 서비스가 한다) |

- **write 포트 조회를 `{Ctx}QueryPort`로 옮길 때 쿼리를 글자 그대로 옮긴다.** 원본에 `orderBy`가 없으면 추가하지 않는다. 정렬을 고치는 것은 동작 변경이라 별도 결정이다.
- **소유 검증의 의미를 바꾸지 않는다.** 예: ceo 가격 목록은 `product.shopId` 일치 + 미삭제가 아니면 404(`PRODUCT_NOT_FOUND`)이고, `ProductOwnerQueryPort#findExposurePeriod`의 `shopId` 비교로 그 조건을 지킨다 — shop **링크** 기준인 `existsProductInShop`은 의미가 달라 쓰지 않는다.
- **이 판정은 ArchUnit으로 강제하지 못한다.** "서비스가 write 포트를 읽은 값이 화면으로 나가는가"는 정적으로 판정할 수 없어 리뷰가 지킨다. 조회 유스케이스에 도메인 서비스를 새로 주입할 때 이 표로 확인한다.

reference 구현: `NoticeLoadPort#findActiveById`·`NoticeSavePort#save`(`application/<ctx>/port/out/write/`) 둘만 노출 — 목록·검색·페이징은 전부 `com.tastyhouse.application.notice.port.out`의 `NoticeQueryPort`·`NoticeManagementQueryPort`(두 포트를 함께 구현하는 `infrastructure:jpa`의 `notice/query/NoticeJpaQueryAdapter` — `@Primary`. 같은 두 포트를 구현하는 MyBatis 레거시 구현 `NoticeMyBatisQueryAdapter`도 있다)가 담당하며, 그 의도는 인터페이스 주석이 아니라 이 절이 소유한다 — java 주석 금지). 락 획득 조회 사례: `reservation` 도메인의 `ReservationSlotSavePort`(`saveImmediately`로 `@Version` 충돌을 커밋 전에 노출). 파일 URL 사례: `file` 도메인의 write 포트는 `save`/`findById`만 노출하고, 응답 URL은 DAO join으로 얻는다(`ShopQueryAdapter#findShopImageUrls`·`MemberQueryAdapter#findProfileImageUrl`). 애그리거트 로드가 응답의 다른 필드나 소유권 검증 때문에 필요한 경로도 **이미지 URL만** 투영으로 분리한다.

## 인바운드 포트 ArchUnit 규칙 6종 (완전 매핑 컴파일 게이트)

인바운드 포트(`..application.port.in..`)의 경계를 지키는 규칙은 아래와 같다. 제목의 "6종"은 다른 문서가 이 앵커를 링크해 남겨 둔 이름이다. `..port.in..` 대상이 실재하므로(`RuleAnchorTest#inboundPortsExist` ≥ 891) **`allowEmptyShould(true)`를 쓰지 않는다**.

| 규칙 | 위치 | 강제 내용 |
|---|---|---|
| `webAdaptersShouldNotDependOnApplicationServices` | `{web,admin,ceo}-api` | `..adapter.in.web..`는 `..application.service..` 구체 클래스 의존 금지 — 접미어가 아닌 **패키지**로 잡아, 비표준 접미어 파사드까지 걸린다. **이것이 완전 매핑의 컴파일 게이트를 받치는 규칙**이다 — 인터페이스만 만들어 두고 컨트롤러가 구체 클래스를 계속 주입하면 경계는 이름만 남는다 |
| `useCaseServicesShouldImplementExactlyOneUseCase` | application | 유스케이스 서비스는 `port.in` 인터페이스를 정확히 1개 구현 — "포트 없이 빈 주입만 우회"를 막는다 |
| `useCasesShouldDeclareSingleOperation` | application | web·admin·ceo 출처 `port.in` `*UseCase`는 추상 메서드 1개 |
| `useCaseServiceNameShouldMatchPort` | application | 서비스 단순명 = 포트명의 `UseCase`→`Service` |
| `useCaseServicesShouldHaveSinglePublicOperation` | application | 생성자를 뺀 public 메서드 1개 |
| `commandServicesShouldNotDependOnRequestRecords` | application | 명령 유스케이스 서비스(`UseCaseServices.commands()` — 구현 포트가 `…QueryUseCase`가 아닌 유스케이스 서비스)는 `..request..` 의존 금지 |
| `commandRecordsShouldBeBoundaryTyped` | application | `..port.in..`은 `com.tastyhouse.domain..`·`infrastructure..`·`org.springframework.web..` 의존 금지 |
| `commandRecordsShouldNotHoldMultipartFile` | application | `..port.in..`의 **필드**로 `MultipartFile` 금지 |
| `portInShouldNotDependOnWebPlumbing` | application | `..port.in..`은 `web.bind`·`web.servlet`·`http`·`jakarta.servlet` 의존 금지 |

유스케이스 서비스 1:1 규칙 4개는 대상 하한 580을 스스로 단정하고, 각각 반증 probe(포트 2개를 구현하는 임시 클래스 등)로 실패를 확인했다.

### 규칙의 현재 위치 — 모듈 재편 후 인벤토리 (챕터 06 갱신)

**레이어 규칙은 "검사 대상 클래스가 어느 모듈에 사는가"로 위치가 정해진다** — ArchUnit은 자기 모듈의 클래스만 볼 수 있기 때문이다. 규칙을 찾을 때도 "무엇을 검사하는가"가 아니라 대상 클래스의 모듈로 판단한다. 규칙 개수는 각 테스트 파일이 정본이다.

| 테스트 위치 | 대상 |
|---|---|
| `application-core/.../architecture/LayerRulesTest` | 4개 앱 **공통** — 유스케이스 서비스(CQRS·1:1)·Command record·`port/in`·servlet-free·adapter 역참조·읽기 계약·모듈 경계(`listenersAndConfigsShouldResideInCore`·`coreShouldNotContainUseCasesOrOrchestrators`·`coreBeansShouldOnlyDependOnCoreVisibleTypes`·`configurationsShouldNotRegisterStereotypedClasses`). CQRS 교차 주입 규칙의 대상은 `UseCaseServices.commands()`/`queries()`다. `testImplementation`으로 앱 모듈 4개까지 함께 본다 |
| `application-core/.../architecture/BatchSchedulerRulesTest` | batch 고유(`*SchedulerService`·잡 UseCase 엄격판) + exact anchor |
| `{web,admin,ceo}-api/.../architecture/LayerRulesTest` | 컨트롤러·Request record + **모듈 전역 domain-free·부트스트랩 포트 주입·가시성** (어댑터가 지킬 것만) |
| `batch-module/.../architecture/LayerRulesTest` | `@Scheduled` 트리거 |
| `infrastructure/jpa/.../architecture/LayerRulesTest` | infra 계층 방향(위 절) |
| `domain/.../architecture/{DomainPurityTest,ContextBoundaryTest}` | 프레임워크 순수성 · 컨텍스트 수평 경계 |
| `application-core/.../architecture/RuleAnchorTest` | 공허 통과 검출(아래) — **앱별 하한**을 유지해 한 앱이 통째로 사라지는 것을 잡는다. `commandServicesExist`(≥313)·`queryServicesExist`(≥267)는 `UseCaseServices` 술어로 센다. `moduleUseCaseCounts` web ≥179 · admin ≥207 · ceo ≥194 · batch =11 · core =0, `inboundPortsExist` ≥891 |

**계층을 모듈로 분리했기에 표현 가능한 규칙** — 한 모듈에 두 계층이 함께 있으면 컨트롤러가 정당하게 서블릿 타입을 쓰므로 모듈 전역 금지를 걸 수 없다:

| 규칙 | 위치 | 강제 내용 |
|---|---|---|
| `applicationMustBeServletFree` | `{앱}-application` 4곳 | 모듈 전체 ✗ `jakarta.servlet..`·`org.springframework.web..`. **batch만 `MultipartFile` carve-out 없이 완전 servlet-free**(HTTP 경계·업로드가 없어서) |
| `applicationMustNotDependOnAdapters` | `{앱}-application` 4곳 | ✗ `com.tastyhouse.{webapi,adminapi,ceoapi,batch}..` (역참조 금지) |
| `apiModuleMustNotContainApplicationLayer` | `{web,admin,ceo}-api` 3곳 | api 모듈에 `@Service` 빈 재등장 금지. 짝 규칙 `restControllersShouldResideInWebAdapterPackage`가 `@RestController` 위치를 `..adapter.in.web..`으로 고정 |
| `apiModuleShouldBeDomainModelFree` | `{web,admin,ceo}-api` 3곳 | 모듈 전역 ✗ `com.tastyhouse.domain..`, carve-out 없음 — 짝 규칙 `controllersShouldBeDomainFree`도 같은 금지. presentation 컴파일 클래스패스에 `domain`이 없으므로(api-common·security-module은 `application`에 의존) 이 규칙은 회귀를 잡는 2차 방어선이다. 패키지 술어가 아니라 모듈 전역이라 `config..`·`security..`·`exception..` 사각지대가 없다. **batch-module에는 두지 않는다** — 컨트롤러·`config..`가 없고 클래스가 `@Scheduled` 트리거 7개 + 부트스트랩뿐이라 `schedulersShouldDependOnUseCasesOnly`가 이미 포트 주입을 강제한다 |
| `seedersShouldDependOnUseCasesOnly` | `{admin,ceo}-api` 2곳 | `..config..`는 `..application..service..` 구체 클래스 의존 금지. `webAdaptersShouldNotDependOnApplicationServices`(`..adapter.in.web..` 한정)의 사각지대 보완. 시더가 없는 web-api·`config..`가 없는 batch-module에는 두지 않는다(공허 통과 회피) |
| `applicationShouldNotDependOnSwagger` | `{admin,ceo,web}-application` 3곳 | 모듈 전체 ✗ `io.swagger..`. "유스케이스 계층은 API 문서화 도구를 알지 않는다(Response 조립은 api 모듈 담당)" |
| `applicationShouldNotDependOnApiCommon` | `{admin,ceo,web}-application` 3곳 | 모듈 전체 ✗ `com.tastyhouse.apicommon..`. `PaginationResponse`·`ApiResponse` 같은 HTTP 래퍼는 표현 계약이므로 유스케이스 계층이 조립하지 않는다(application은 `PageResult`를 반환하고 컨트롤러가 감싼다). `build.gradle`에 api-common 의존이 없어 빌드 그래프가 1차 방어선이고, 이 규칙은 클래스패스에 대상이 없는 **휴면** 상태가 정상이다 — 의존 한 줄이 되돌아오는 회귀를 잡는 용도라 삭제하지 않는다 |

**`allowEmptyShould(true)`는 리포 전체에서 0건이며, 새로 도입하지 않는다.** `noClasses().that()...`은 대상이 0건이어도 조용히 통과하므로, 규칙이 대상을 잃으면 공허 통과를 여는 대신 **규칙을 지우거나 anchor를 고친다**.

- **`RuleAnchorTest`가 이 원칙을 자동 검증한다**: 각 규칙의 anchor 개수(명령·조회 유스케이스 서비스(`UseCaseServices` 술어)·`..port.in..`·모듈 전체)를 직접 세어, 클래스가 모듈 사이를 옮겨 다니다 대상이 통째로 사라지면 빌드를 실패시킨다. web/admin/ceo는 컨텍스트가 늘어나는 것이 정상이라 **하한**(`isGreaterThanOrEqualTo`)으로, batch는 규모가 작아 일치로 검사한다.
- **다만 anchor는 falsifiability를 보증하지 않는다**: 그것이 세는 것은 "규칙이 대상 클래스를 갖는가"이지 "규칙이 실패할 수 있는가"가 아니다. 상당수 규칙은 **금지 대상 패키지가 클래스패스에 아예 없어** 위반 코드가 애초에 컴파일되지 않는 **휴면** 상태다 — 계층을 실제로 강제하는 것은 ArchUnit이 아니라 build.gradle이고(그것이 모듈 분리의 요점이다), 휴면 규칙은 누군가 의존 한 줄을 되돌리는 **회귀를 잡는 2차 방어선**이다. 이 구분은 `application-core/AGENTS.md`가 기록해 두었다.

**`commandRecordsShouldBeBoundaryTyped`와 `commandRecordsShouldNotHoldMultipartFile`이 나뉜 이유**: ArchUnit 의존 그래프는 같은 패키지의 **UseCase 인터페이스 메서드 파라미터**까지 잡습니다. 업로드 연산은 `method(XxxCommand, MultipartFile)`이 규정된 형태이므로 전자에서 `org.springframework.web.multipart..`를 예외로 빼고, 실제로 금지하는 것(Command **필드**로 싣기)은 후자가 따로 막습니다.

### 세 규칙이 동시에 걸리는 지점 — multipart 문자열 파트의 파싱 위치

`ShopStorePriceVerificationApiController`의 `items`(JSON 배열 문자열 파트)처럼 **전송 형식을 풀어야 하는 값**은 파싱 위치가 규칙 셋에 동시에 걸립니다.

- 컨트롤러에서 파싱 → `controllersShouldBeDomainFree` 위반(파싱 실패를 `BusinessException`으로 번역해야 함)
- Request record에서 파싱 → `requestRecordsShouldBeDomainAndInfraFree` 위반(같은 이유)
- 서비스에서 Request를 받아 파싱 → `commandServicesShouldNotDependOnRequestRecords` 위반

**셋을 모두 만족하는 유일한 형태는 Command가 원문 문자열을 경계 타입 `String`으로 담아 넘기고, 서비스가 그것을 중첩 Command로 파싱하는 것입니다.** 파싱 실패와 빈 목록이 같은 `ErrorCode`로 나가던 계약도 이때 그대로 보존됩니다(둘 다 서비스가 던짐). 비슷한 multipart 파트를 새로 만들 때 이 형태를 따릅니다.

## application 서비스 CQRS 분리 규칙 (`{도메인}CommandService`/`{도메인}QueryService`)

**유스케이스 하나 = 포트 하나 = 서비스 하나다.** 제목의 `{도메인}CommandService`/`{도메인}QueryService`는 다른 문서가 이 앵커를 링크해 남겨 둔 이름이다 — 지금은 도메인당 서비스 한 쌍이 아니라 연산마다 서비스가 하나다([결정 0043](../../application-core/AGENTS.md#decision-0043)). batch의 `*SchedulerService` 11개도 UseCase 1개 = 서비스 1개다.

| 항목 | 규칙 |
|---|---|
| 명령 포트·서비스 | `{도메인}{동작}UseCase` / `{도메인}{동작}Service` — 예: `PaymentCreateUseCase` / `PaymentCreateService`. Command record와 이름이 한 줄로 맞물린다(`PaymentCreateCommand`) |
| 조회 포트·서비스 | `{도메인}{관점}QueryUseCase` / `{도메인}{관점}QueryService` — 예: `PaymentDetailQueryUseCase` / `PaymentDetailQueryService` |
| 명령/조회 판별 | **구현한 포트 이름이 `QueryUseCase`로 끝나는가** (testFixtures `com.tastyhouse.architecture.UseCaseServices#commands()`·`#queries()`) |
| 트랜잭션 | 클래스 레벨 — 명령은 `@Transactional`, 조회는 `@Transactional(readOnly = true)`. PG 왕복·재시도 루프·인증처럼 트랜잭션을 걸면 안 되는 서비스는 걸지 않는다 — 예: `PgPaymentConfirmService`·`PaymentCancellationProcessor`와 그것을 부르는 `PaymentCancelService`·`PaymentManagementCancelService`·`OrderManagementStatusChangeService`는 트랜잭션 없음 |
| 공유 헬퍼 | 한 연산 전용이면 그 서비스로, 순수 변환이면 대상 record의 `from(...)`(예: `PaymentViewResult.from(PaymentResult)`), 포트가 필요하면 같은 패키지의 `{도메인}{명사}Reader` |
| 가드 — 판별 술어 | testFixtures `com.tastyhouse.architecture.UseCaseServices` — `isUseCaseService`(`..service..`의 비인터페이스 + `port.in` 인터페이스 구현 + batch 출처 제외) / `isQueryService`(구현 포트명이 `QueryUseCase`로 끝남) / `isCommandService`(나머지). `commandServicesShouldNotDependOnQueryPorts`·`queryServicesShouldNotDependOnWritePorts`·`commandServicesShouldNotDependOnRequestRecords`가 `commands()`/`queries()`로 대상을 고른다 |
| 가드 — 1:1 강제 | application `LayerRulesTest`: `useCaseServicesShouldImplementExactlyOneUseCase`(`port.in` 인터페이스 정확히 1개 구현) · `useCasesShouldDeclareSingleOperation`(web·admin·ceo 출처 `port.in` `*UseCase`는 추상 메서드 1개 — 오버로드도 금지) · `useCaseServiceNameShouldMatchPort`(서비스명 = 포트명의 `UseCase`→`Service`) · `useCaseServicesShouldHaveSinglePublicOperation`(생성자를 뺀 public 메서드 1개). 대상 하한 580 |
| 가드 — anchor(`RuleAnchorTest`) | 술어 기반 `commandServicesExist` ≥313 · `queryServicesExist` ≥267, `moduleUseCaseCounts` web ≥179 · admin ≥207 · ceo ≥194 · batch =11 · core =0, `inboundPortsExist` ≥891 |

- **도메인 서비스는 명사형, 유스케이스 서비스는 동사형이다** — `PaymentConfirmationService`(도메인) vs `PgPaymentConfirmService`(유스케이스).
- **오버로드는 이름으로 나눈다** — 소유자 검증 조회와 식별자만으로의 조회 → web `ReservationDetailQueryUseCase`(회원 본인 검증)/ceo `ReservationDetailByIdQueryUseCase`(검증된 상태 전이 직후 재조회 전용).
- **유스케이스 1:1 분리(포트당 연산 1개·서비스 1개)는 인바운드(`port.in` UseCase·서비스)에만 적용한다** — 아웃바운드 `port.out`과 jpa `*QueryAdapter`는 대상이 아니다. 포트는 쓰는 쪽 기준(ISP)으로, 어댑터는 응집도로 크기를 정한다. 근거는 `infrastructure/jpa/AGENTS.md`의 [`<ctx>/query/` 절](../../infrastructure/jpa/AGENTS.md#ctxquery--read-어댑터-cqrs-query-측-개정됨--읽기-경로-포트화) "유스케이스 1:1 분리는 read 어댑터에 적용하지 않는다" 항목에 있다. 1:1 규칙의 근거는 `backend/application-core/AGENTS.md`의 "유스케이스 서비스 1:1 규칙 4종" 항목.
- reference: `backend/web-application/src/main/java/com/tastyhouse/application/payment/service/`의 결제 유스케이스 서비스들과 `backend/web-api/src/main/java/com/tastyhouse/webapi/payment/adapter/in/web/PaymentApiController.java`.

**명령과 조회를 클래스로 나누는 이유**: 한 클래스에 담으면 트랜잭션 속성(`readOnly` 여부)이 메서드마다 갈리고, 쓰기 경로가 필요 없는 조회에도 write 포트가 주입돼 의존이 과해진다. 클래스 단위로 나누면 트랜잭션 속성이 클래스 하나에 일관되게 걸리고, 주입 대상이 곧 그 클래스의 역할을 증명한다.

- **위치 — 완전 매핑 패키지 배치**: 계층 경계는 모듈이, 앱 경계는 `{앱}-application` 모듈이 표현한다.

  ```
  {앱}-api/         <ctx>/adapter/in/web/           컨트롤러 + request/
  {앱}-api/         <ctx>/adapter/in/web/response/  표현 계약(Response record)
  {앱}-application/ <ctx>/port/in/                  UseCase 인터페이스 + Command record
  {앱}-application/ <ctx>/service/                  유스케이스 서비스 (2개 앱 이상이 쓰는 도메인 서비스만 application-core)
  ```

  경로에 `application` 세그먼트가 없다(모듈명이 그 역할을 한다). `request/`는 매핑이 어댑터 책임이므로 api 쪽에 있다. `response/`도 api 쪽이다 — 유스케이스 계층에 Swagger·HTTP 표현을 두지 않으므로 application 모듈은 `io.swagger` import가 0건이다.

  **worked example — `ceo-api`의 shop 컨텍스트(영업시간)**: 한 연산이 네 파일에 어떻게 흩어지는지의 형태다.

  | 역할 | 실제 경로 |
  |---|---|
  | 인바운드 어댑터 | `ceo-api/.../ceoapi/shop/adapter/in/web/ShopBusinessHourApiController.java` |
  | 인바운드 포트 + Command | `ceo-application/.../application/shop/port/in/ShopBusinessHourOwnerCreateUseCase.java`·`ShopBusinessHourOwnerCreateCommand.java` |
  | 서비스 구현 | `ceo-application/.../application/shop/service/ShopBusinessHourOwnerCreateService.java` |
  | 읽기 포트(아웃바운드) | `application-core/.../application/shop/port/out/ShopBasicInfoQueryPort.java`(소유 모듈은 언제나 코어) |

  컨트롤러는 `ShopBusinessHourOwnerCreateUseCase` 같은 연산별 UseCase만 주입하고 서비스 구현을 알지 않으며(`webAdaptersShouldNotDependOnApplicationServices`, 그리고 `apiModuleMustNotContainApplicationLayer`가 api 모듈에 서비스가 생기는 것 자체를 막는다), 조회 측 `ShopBusinessHourListQueryService`는 jpa DAO가 아니라 `ShopBasicInfoQueryPort` 인터페이스를 주입한다(영업시간 조회는 web 전용 `ShopQueryPort`가 아니라 공용 `ShopBasicInfoQueryPort#findBusinessHours`다).
- **역할과 주입 대상**:
  - 명령 유스케이스 서비스 — `@Transactional`. 해당 **`{도메인}{동작}UseCase`를 implements**한다. **Command를 수신**해 도메인 타입으로 승격(`XxxId.of`/`Enum.from`)하고, **write 포트**(`{도메인}LoadPort`·`{도메인}SavePort`)와 **도메인 서비스**(포트를 받으면 `application/<ctx>/service/`, 포트 없는 순수 계산기·정책은 domain `<ctx>/model/`)를 주입한다. 도메인 변경 후 [명시적 save](persistence.md#도메인-모델--jpa-엔티티-분리-규칙-선별-적용-persistence는-infrastructure-module로)를 호출한다.
  - 조회 유스케이스 서비스 — `@Transactional(readOnly = true)`. 해당 **`{도메인}{관점}QueryUseCase`를 implements**한다. infrastructure DAO가 아니라 **`{Ctx}QueryPort`를 주입**하며(위 [api 모듈 QueryDSL·infra 전면 금지 규칙](api-layer.md#api-모듈-querydslinfra-전면-금지-규칙-archunit-강제--챕터-04로-완료) 참조), **`*Result`를 그대로 반환하고 Response 조립은 api 모듈의 Response record가 한다**(이 서비스에 매퍼가 없다).
- **컨트롤러는 UseCase 인터페이스만 주입한다**: 컨트롤러 생성자에 `application/service/`의 구체 클래스가 등장하지 않는다. 이것이 인바운드 포트 도입의 실익인 컴파일 게이트가 실제로 작동하는 지점이다.
- **서비스 간 협력도 UseCase 인터페이스로 주입한다**: UseCase를 구현한 클래스는 application 안에서도 구체 타입으로 주입하지 않는다([결정 0033](../../application-core/AGENTS.md#decision-0033)).
  - 협력 메서드가 domain-free 타입(`port.out` `*Result`·원시값)만 주고받으면 UseCase 인터페이스에 선언한다.
  - 도메인 타입을 주고받는 단순 위임이면 위임을 없애고, 그 타입을 소유한 write 포트나 도메인 서비스를 직접 주입한다.
  - **domain-free 타입이어도 포트·UseCase 호출 한 줄을 넘겨주기만 하는 협력 빈은 두지 않는다** — 호출부가 그 포트나 UseCase를 직접 주입한다(`docs/tasks/delegation-wrapper-removal/backend.md`).
  - 위임을 걷어낼 때는 그 위임 대상이 제공하던 `@Transactional` 속성을 호출부로 옮긴다.
  - `application` `LayerRulesTest#servicesShouldDependOnUseCasesNotImplementations`가 강제하고, `commandServicesShouldNotDependOnQueryPorts`의 금지 대상에 `*QueryUseCase`를 넣어 CQRS 우회를 막는다.
  - 상세는 `application-core/AGENTS.md`의 "QueryUseCase에는 컨트롤러 표면만 올린다" 절.
- **`MultipartFile`은 서비스 파라미터로만 허용하고 Command 필드로는 금지한다**: 업로드 자체를 받는 경계 타입이라 서비스 시그니처에 남기는 것은 허용하되(파일 업로드 흐름을 재설계하지 않기 위함), **Command에는 업로드 결과 참조**(파일 식별자·URL)만 담는다. Command가 서블릿 업로드 타입을 보유하면 application 계층이 web 플럼빙에 결합되고, 직렬화·재실행이 불가능해진다.
  - **업로드 포트 추상화를 두지 않는다**: 이 예외 때문에 application이 `org.springframework:spring-web` 한 좌표를 직접 선언한다. 프레임워크-프리 업로드 표현(`UploadPayload` record)을 두고 컨트롤러가 변환하면 application이 완전 프레임워크-프리가 되지만, 3앱 업로드 경로 전수 재설계와 스트리밍/임시파일 시맨틱 검증이 따라붙는다. starter-web 전체가 아니라 `spring-web` 한 좌표만 남아 오염 범위가 최소라 감수한다.
- **서로의 의존을 교차 주입하지 않는다**: **명령 서비스는 `..query..`·읽기 포트를 주입하지 않고, 조회 서비스는 write 포트를 주입하지 않는다.** 이 두 금지가 CQRS 분리를 실제로 지탱하는 지점이다 — 한쪽이라도 허용하면 클래스는 둘로 나뉘었지만 의존 그래프는 여전히 하나로 뭉쳐 있어, 조회 트랜잭션에서 쓰기가 일어나거나 명령 경로가 표현용 투영에 결합되는 것을 막을 수 없다. 명령 처리 후 응답이 필요하면 **명령은 식별자만 반환하고 컨트롤러가 조회 UseCase로 재조회**한다.
- **앱 간 같은 이름은 두지 않는다**: 소비자가 다르면 조회 범위·응답 형태가 다르므로 통합하지 않되, simple name은 앱 간 유일해야 하므로 아래 `Management`/`Owner` 한정어 규칙을 따른다.

reference 구현: `admin-application`의 `notice/service/NoticeUpdateService`(write 포트 `NoticeLoadPort`·`NoticeSavePort` 주입, 변경 후 명시적 `save`)·`notice/service/NoticeManagementListQueryService`(`NoticeManagementQueryPort` 주입, `*Result` 반환), `web-application`의 `notice/service/NoticeListQueryService`(조회 전용이라 명령 서비스 없음)·`faq/service/FaqListQueryService`·`FaqCategoryListQueryService`, `web-application`의 `reservation/service/ReservationCreateService`(도메인 서비스 `ReservationBookingService`를 경유하는 명령 — 재시도 루프 때문에 트랜잭션 경계를 별도 `ReservationBookingExecutor`가 갖는 예외 형태).

## 앱 간 타입명 충돌 시 `Management`/`Owner` 한정어 상시 적용 규칙 (Result·Port·UseCase·Service·Command·협력 빈)

**admin 전용 Result와 web(비-admin) Result가 같은 `port.out` 패키지에서 이름이 충돌하면, `Management` 한정어를 붙여 구별한다 — 이는 상황에 따른 선택이 아니라 상시 적용 규칙이다.** 조회 계약은 `com.tastyhouse.application.<ctx>.port.out` 한 패키지에 있고 **web·admin·ceo Result가 같은 패키지·같은 모듈(`application-core`)에 공존**한다. 그래서 "모듈이 분리되면 충돌이 사라지니 한정어를 제거할 수 있다"는 여지가 없다 — 한정어는 영구적이다.

- **네이밍 형태**: `{도메인}Management{용도}Result`. `Management`는 "누가(관리자)"가 아니라 **"무엇을 위한 것인가(관리 화면 목록/상세)"** 를 표현하므로, [admin 전용 네이밍 규칙](code-style.md#admin-전용-네이밍-규칙-메서드타입명에-admin-flavor-admin-접두접미중간어-금지)이 금지하는 역할 마커 `Admin`을 쓰지 않으면서 admin 성격을 이름에 담을 수 있다.
- **충돌하지 않으면 순수명을 쓴다**: 비-admin 형제가 없으면 한정어 없이 순수 도메인명을 쓴다(예: `MemberListItemResult`, `BugReportListItemResult`). 한정어는 충돌 해소 수단이며 admin 여부의 표식이 아니다.
- **필드 셋이 다른 admin/web Result는 통합하지 않는다**: 이름이 비슷하다고 두 Result를 하나로 합쳐 상위집합 필드를 갖게 만들지 않는다. admin 목록에만 필요한 필드(비노출 여부·내부 상태·감사 시각 등)를 web 응답 경로에도 흘려보내면 **과잉 노출**이 되고, 어느 필드가 어느 화면 계약인지 추적할 수 없게 된다. 필드 셋이 다르면 별도 record로 유지하고, 각각 자기 소비자가 실제 쓰는 필드만 갖는다([query DAO·QueryPort 소유 규칙](#query-daoqueryportresult-dtosearchcondition-소유-규칙-읽기-계약은-전부-application-core가-소유-구현은-infrastructurejpa)의 "실제 쓰는 필드만 이관"과 동일 취지).
- **`SearchCondition`도 같은 원칙**: admin/web 검색 조건이 충돌하면 동일하게 `Management`로 구별하고, 조건 필드가 다르면 통합하지 않는다.
- **적용 대상**: 이 규칙은 `Result`·`SearchCondition`·`QueryPort`뿐 아니라 **인바운드 포트(`*UseCase`)·서비스(`*Service`)·명령(`*Command`)·협력 빈(`*Reader`·`*View`)까지** 적용한다. 근거는 **web·admin·ceo 세 앱의 타입이 같은 자바 패키지(`com.tastyhouse.application..`, split package)를 쓰므로**, simple name이 앱 안에서만이 아니라 **앱 간에도 유일**해야 하기 때문이다(같은 FQCN은 `SplitPackageUniquenessTest`가 실패시킨다).
- **앱별 한정어 배정**: **web은 순수명을 유지하고, admin은 `Management`, ceo는 `Owner`를 붙인다.** 충돌하는 앱 조합에 따라 다음과 같이 정해진다.
  - web ↔ admin: web 순수명 유지, admin만 `Management` (예: `NoticeListQueryService`(web) / `NoticeManagementListQueryService`(admin))
  - web ↔ ceo: web 순수명 유지, ceo만 `Owner` (예: `ShopOriginInfoQueryService` / `ShopOriginInfoOwnerQueryService`)
  - **admin ↔ ceo: 둘 다 개명한다** — 한쪽만 바꾸면 남은 쪽의 순수명이 "web 소유"라는 이 규칙의 기본 배정과 어긋나 다음 충돌 때 다시 흔들린다. 선례 `ShopNoticeManagementQueryPort`/`ShopNoticeOwnerQueryPort`
  - 3앱 충돌: web 순수 / admin `Management` / ceo `Owner` (예: `ShopQueryPort`(web) / `ShopManagementQueryPort`(admin) / `ShopOwnerQueryPort`(ceo))
  - 형제가 없는 admin 단독·batch 타입은 순수명을 유지한다. 한정어는 충돌 해소 수단이지 앱 소속의 표식이 아니다.
- **한정어 삽입 위치**: **도메인 명사구 뒤, 동작·용도 어 앞**에 넣는다. 용도 어는 `Query`·`Command`·`Create`·`Update`·`Delete`·`Assign`·`Unassign`·`Withdraw`·`Reader`·`View`·`UseCase`·`Service` 등이다. `Verification`·`SoldOut`처럼 **명사구의 일부인 단어는 용도 어가 아니므로** 그 앞이 아니라 뒤에 붙인다 — `StorePriceVerificationOwnerReader`(삭제된 클래스 — 명명 예시로만 남긴다)(`StorePriceOwnerVerificationReader` 아님), `ProductSoldOutManagementCommand`.
- **인증 컨텍스트는 `Management`/`Owner`가 아니라 주체명을 쓴다**: `TokenService`·`JwtTokenProvider`·`CustomUserDetails`·`{주체}LoginService`·`{주체}LogoutService` 등 연산별 인증 서비스와 그 UseCase·`AuthLoginCommand`·`JwtResult`는 화면 용도가 아니라 **인증 주체**가 다른 것이므로 `Member`(web)/`Admin`/`Ceo` 접두를 쓴다(위 [admin 전용 네이밍 규칙](code-style.md#admin-전용-네이밍-규칙-메서드타입명에-admin-flavor-admin-접두접미중간어-금지)의 인증 주체 예외 참조). `CustomUserDetails`는 `{주체}UserDetails`가 된다. `security-core`의 부모 클래스 `com.tastyhouse.security.jwt.JwtTokenProvider`는 앱 타입이 아니므로 개명하지 않는다.

reference 구현: `com.tastyhouse.application.faq.port.out`(`FaqCategoryManagementResult` vs web용 `FaqCategoryResult`, `FaqManagementListItemResult` — 같은 패키지 공존이 확정된 사례), `com.tastyhouse.application.event.port.out`(`EventManagementListItemResult`/`EventManagementDetailResult` vs `EventListItemResult`/`EventDetailResult`), `com.tastyhouse.application.order.port.out`(`OrderManagementListItemResult` vs `OrderListItemResult`), `com.tastyhouse.application.notice.port.out`(`NoticeManagementListItemResult` vs `NoticeListItemResult`). 충돌 없어 순수명을 쓴 사례: `member`/`bug`/`coupon` 도메인의 `MemberListItemResult`/`BugReportListItemResult`/`CouponListItemResult`.

## 조회 포트 소비자별 분할 규칙 (포트명은 반환 Result 계열을 승계 — 챕터 04)

**한 조회 포트에 여러 앱의 조회가 섞여 있으면 앱별 인터페이스로 쪼개고, 각 앱이 자기 계약만 소유한다.** "포트를 공유한다"는 것은 대부분 **타입만 같을 뿐 서로 다른 메서드를 쓴다는 뜻**이다 — 한 포트를 여러 앱이 쓰면 각 앱이 쓰지 않는 메서드까지 의존하게 된다.

- **포트명은 그 포트가 반환하는 `Result` 계열의 이름을 승계한다.** Result는 이미 위 [`Management` 한정어 규칙](#앱-간-타입명-충돌-시-managementowner-한정어-상시-적용-규칙-resultportusecaseservicecommand협력-빈)으로 앱별 충돌이 해소돼 있으므로, 포트가 그것을 따르면 **새 규칙 없이 충돌이 재발하지 않는다**. 예: `findAllBanners`가 `BannerManagementListItemResult`를 반환하므로 그 포트는 `BannerManagementQueryPort`다.
  - **(규칙 보완 — large-class-split 덩어리 01) 한 포트가 반환하는 Result 계열이 여럿이면 성격명을 쓴다.** 승계할 Result 이름이 하나로 정해지지 않을 때(예: 오늘의 할인 `TodayDiscountProductResult`·검색 `SearchProductItemResult`·가게 메뉴 `ShopProductItemResult`·인기 메뉴 `PopularProductItemResult`를 함께 돌려주는 포트) Result 이름 하나를 골라 붙이지 않고, 그 묶음의 성격을 이름으로 쓴다 — `ProductStorefrontQueryPort`(손님 화면 노출·판매 목록). 이후 덩어리에서 `Classification`·`Media`·`Feed`를 같은 방식으로 쓴다. 성격명도 역할 마커(`Admin`·`Ceo`)가 아니다.

    | 항목 | before | after |
    |---|---|---|
    | Result 계열이 여럿인 포트의 이름 | 규칙 없음(Result 하나를 임의로 승계) | 성격명 `{도메인}{성격}QueryPort` — 예: `ProductStorefrontQueryPort` |
  - **형제가 없는 단독 포트는 한정어 없이 순수명이다** — ceo만 쓰는 `ProductAvailabilityQueryPort`·`ProductOptionGroupQueryPort`(`ProductBbqSyncQueryPort` 선례). `Owner`는 admin 형제가 있는 `ProductApprovalRequestOwnerQueryPort`에만 붙였다(형제 `ProductApprovalRequestManagementQueryPort`).
- **`Management`는 여기서도 "무엇을 위한 것인가(관리 화면)"** 이지 "누가"가 아니다. 따라서 admin과 ceo 어느 쪽이든 관리 화면 계약이면 쓸 수 있다(선례: ceo의 `ShopReviewManagementQueryPort` vs admin의 `ReviewManagementQueryPort` — 도메인 접두로 구분).
- **형제가 이미 `Management`를 점유했으면 `Owner`로 구별한다.** admin 계약이 `*ManagementResult`를 반환해 `Management`를 쓰고 있는데 ceo(점주 관리 화면) 계약도 필요하면, 소유 주체를 담은 `Owner`를 쓴다(예: `ShopNoticeManagementQueryPort`(admin) vs `ShopNoticeOwnerQueryPort`(ceo), `ProductManagementQueryPort`(admin) vs `ProductOwnerQueryPort`(ceo)). **`Admin`·`Ceo` 같은 역할 마커는 금지**가 그대로 유지된다.
- **공유 메서드는 양쪽 인터페이스에 선언만 중복한다.** DAO 구현은 하나를 공유하므로 투영 코드가 복제되지 않으며, 유지비는 선언에 한정된다. **주석 없이 선언만 중복한다**(java 주석 금지 규칙이 우선 — [java 주석 금지 규칙](code-style.md#java-주석-금지-규칙-설계-근거는-agentsmddocsdomain이-소유한다)). 어느 포트끼리 선언이 겹치는지는 아래 reference 목록이 소유한다(예: `ProductQueryPort` ↔ `ProductManagementQueryPort`의 상세·이미지·카테고리 3개, `ProductQueryPort` ↔ `ProductOwnerQueryPort`의 영양·알레르기 2개 — 전부 `ProductQueryAdapter` 한 빈이 구현).
- **겹침이 압도적이면 쪼개지 않는다.** 두 앱이 쓰는 메서드가 거의 같으면 쪼갠 인터페이스가 사실상 같아져 조회 하나를 고칠 때 두 파일을 고쳐야 한다. 이때는 **소유자를 앱이 아니게** 만든다 — 성격을 담은 이름의 공용 포트 하나로 두고 여러 앱이 함께 의존한다(예: `ShopBasicInfoQueryPort`, `ShopSearchManagementQueryPort`). 공용이든 단독이든 계약이 사는 모듈은 `application`으로 같다.
- **구현이 서로 다른 DAO면 선언 중복 대신 공유분을 별도 포트로 뗀다.** 선언을 중복하면 그 계약을 구현하는 DAO마다 본문이 필요한데, 두 DAO가 서로 다른 빈이면 투영 코드가 복제된다(사례: `ReviewTagQueryPort` — admin이 태그 2건 때문에 회원 화면용 `ReviewQueryPort`를 통째로 주입하던 것을 해소).
- **DAO는 분할된 포트를 전부 `implements`하며 본문은 바뀌지 않는다.** 분할 전후로 `@Override` 개수가 같아야 한다(`grep -c '@Override' {DAO}`로 대조). 메서드 누락은 `implements` 미구현으로 컴파일 에러가 나므로 기계적으로 드러난다.
- **application 소비자가 없는 조회는 포트에 두지 않는다.** infra 내부에서만 쓰는 조회는 DAO의 평범한 public 메서드로 남긴다(`MemberReviewCountQueryPort` 선례와 같은 취급). 과거 사례였던 `ShopQueryAdapter#findShopName`은 유일한 소비처 `ReviewOwnerReplyEventListener`가 `application`으로 이동해 infra DAO를 구체 타입으로 주입할 수 없게 되면서 공용 포트 `ShopBasicInfoQueryPort`에 선언됐다(web 전용 `ShopQueryPort`에 넣으면 이 분할 규칙에 어긋난다).

**분할 후 남은 공유 포트는 의도적으로 남긴 것뿐이다** — `ShopBasicInfoQueryPort`(4앱 — web·admin·ceo + 코어 리스너 `ReviewOwnerReplyEventListener`를 통해 batch까지)·`ShopDeliveryTipQueryPort`(web+ceo)·`ReviewTagQueryPort`·`ShopOrderNoticeManagementQueryPort`·`ShopSearchManagementQueryPort`(각 2앱)·`ProductOptionQueryPort`(web+admin) **6개**이며, 전부 위 "겹침이 압도적" 판정을 거쳤다. **그 밖에 어떤 앱도 다른 앱의 계약을 주입하지 않는다.** `ProductOptionQueryPort`는 large-class-split 덩어리 01에서 추가됐다 — web(`ProductOptionsQueryService`)과 admin(`ProductOptionManagementListQueryService`)이 **같은 메서드 `findProductOptions` 하나와 같은 Result `ProductOptionsResult`**를 쓰므로, 앱별로 쪼개면 같은 선언 두 벌이 생길 뿐이다(`ShopBasicInfoQueryPort` 선례).

reference 구현: `com.tastyhouse.application.shop.port.out`(`ShopQueryPort`(web)/`ShopBasicInfoQueryPort`(공용)/`ShopManagementQueryPort`(admin)/`ShopOwnerQueryPort`(ceo) + large-class-split 덩어리 02로 신설된 6개 `ShopClassificationQueryPort`(web)·`ShopClassificationManagementQueryPort`(admin)·`ShopClassificationOwnerQueryPort`(ceo)·`ShopMediaQueryPort`(web)·`ShopMediaManagementQueryPort`(admin)·`ShopMediaOwnerQueryPort`(ceo) — 35개 메서드를 DAO 3개·포트 10개로 재절단한 최대 사례. 기존 4개는 7→2·14→11·8→1·6→2로 줄었고, 같은 메서드를 두 포트가 선언하는 쌍이 3개(`findAmenityAssignments`·`findBannerImages`·`findPhotoCategories` — 쌍마다 구현 빈이 같다)라 선언 38개·구현 35개다. 어댑터 3분할은 `infrastructure/jpa/AGENTS.md`의 "`ShopQueryAdapter` — 가게 설정·관리 화면 조회 전략" 절), `com.tastyhouse.application.product.port.out`(`ProductQueryPort`/`ProductManagementQueryPort`/`ProductOwnerQueryPort` + large-class-split 덩어리 01로 신설된 7개 `ProductStorefrontQueryPort`(web)·`ProductOptionQueryPort`(web+admin 공용)·`ProductBatchQueryPort`(web)·`ProductOptionGroupQueryPort`(ceo)·`ProductAvailabilityQueryPort`(ceo)·`ProductApprovalRequestManagementQueryPort`(admin)·`ProductApprovalRequestOwnerQueryPort`(ceo) — 기존 3개는 15→9·8→4·19→10으로 줄었다. 어댑터도 같은 경계로 6개로 나뉘었다: `infrastructure/jpa/AGENTS.md`의 "`ProductQueryAdapter` — 쿼리 전략" 절), `com.tastyhouse.application.review.port.out`(`ReviewTagQueryPort` — 구현 DAO가 달라 별도 포트로 뗀 사례. large-class-split 덩어리 04로 신설된 `ReviewFeedQueryPort`(web, 7개) — 베스트·최신·팔로잉·가게/상품별·평점대별 피드를 `ReviewQueryPort`(17 → 10)에서 떼어 낸 것으로, 반환 Result가 `Best*`·`Latest*` 두 계열이라 성격명 `Feed`를 썼다. 피드 7개를 쓰는 서비스 4개와 나머지 10개를 쓰는 서비스 8개가 겹치지 않는다. web 단독이라 공용 포트는 늘지 않았다. 어댑터도 같은 경계로 `ReviewFeedQueryAdapter`가 나뉘었다: `infrastructure/jpa/AGENTS.md`의 "`ReviewQueryAdapter` — 쿼리 전략" 절).
