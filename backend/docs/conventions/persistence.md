# backend 컨벤션 — 영속성(JPA·QueryDSL)

> 다루는 범위: 도메인 모델/엔티티 분리, enum↔DB 매핑, JpaRepository 금지, QueryDSL 조립·종결 형태, 낙관적 락 재시도, 경합 값 쓰기(잠금·조건부 UPDATE·`@Version` 선택).
> 이 문서는 [`backend/CLAUDE.md`](../../CLAUDE.md)의 라우팅 표에서 연결되는 상세판입니다. 다른 주제의 규칙은 같은 폴더의 다른 문서에 있습니다.

## enum ↔ DB 컬럼 매핑 규칙 (엔티티 enum 컬럼은 `String` 필드 + `@Column(columnDefinition = "VARCHAR(n)")`)

**JPA 엔티티는 도메인 enum을 필드로 갖지 않는다 — enum 컬럼은 `String` 필드 + `@Column(length = n, columnDefinition = "VARCHAR(n)")`이다(`@Enumerated` 0건).** String ↔ enum 변환은 jpa `XxxMapper`가 맡는다 — `name()`으로의 강등은 `XxxMapper#toEntity`/`#applyChanges`, `valueOf`로의 승격은 `XxxMapper#toDomain`. DB 컬럼(`schema.sql`/`alter.sql`)도 네이티브 MySQL `ENUM(...)`이 아닌 `VARCHAR(n)`로 정의합니다.

**왜 엔티티 필드를 enum으로 두지 않는가**: 조회 DAO 31개 파일이 String 컬럼을 193곳에서 쓴다. 필드를 enum으로 바꾸면 QueryDSL path 타입이 `StringPath`에서 `EnumPath`로 바뀌는데, `Projections.constructor`로 `String` 컴포넌트 Result에 투영하는 코드는 **컴파일은 통과하고 런타임에만** 깨진다(`Projections.constructor`는 투영 타입의 컴파일 게이트가 없다)([결정 0031](../../infrastructure/jpa/AGENTS.md#decision-0031)).

- **상수명 문자열을 저장한다(ORDINAL 금지)**: 선언 순서가 아니라 상수 이름을 저장해야 상수 추가·재배열이 기존 데이터 의미를 바꾸지 않는다. 이 규칙을 jpa `XxxMapper`(`name()`/`valueOf`)와, 비교값을 도메인 enum `name()`으로 만들어 포트 인자로 넘기는 application이 지킨다. **엔티티 `String` 필드에 `ordinal()`이나 표시 문구(`getDescription()`)를 넣지 않는다.**
- **`columnDefinition = "VARCHAR(n)"`을 `length`와 함께 병기한다.** 필드가 `String`이면 Hibernate는 `VARCHAR`를 기대하므로 `columnDefinition`이 없어도 `ddl-auto: validate`는 통과한다. 그래도 병기하는 이유는 (1) `n`이 `schema.sql`의 길이를 문서화하는 자리이고, (2) 누군가 필드를 enum으로 바꾸면 아래 장애가 즉시 재발하기 때문이다. **새 문자열-코드 컬럼도 `length = n, columnDefinition = "VARCHAR(n)"`을 병기한다.**
  - **enum 필드에서 `columnDefinition`이 빠지면 생기는 장애**: 이 프로젝트는 Spring Boot 3.2.x(**Hibernate ORM 6.4.x**) + MySQL이며 `hibernate.dialect`를 명시하지 않아 `MySQLDialect`가 자동 감지됩니다. **Hibernate 6.2+ 부터 `MySQLDialect`는 `@Enumerated(EnumType.STRING)` enum을 기본으로 네이티브 `ENUM('a','b',...)` 컬럼 타입으로 매핑**합니다. 따라서 enum 필드에 `columnDefinition` 없이 `@Column(length = 20)`만 두면, DB 컬럼이 `VARCHAR(20)`이어도 **Hibernate는 `ENUM(...)`을 기대**하게 되어 `ddl-auto=validate`에서 부팅이 실패합니다(`BugReport`에서 실제로 발생):

```
SchemaManagementException: Schema-validation: wrong column type encountered in column [category] in table [BUG_REPORT];
found [varchar (Types#VARCHAR)], but expecting [enum ('payment',...) (Types#ENUM)]
```

  `columnDefinition = "VARCHAR(n)"`을 명시하면 Hibernate가 dialect 기본 enum 매핑 대신 그 타입을 그대로 기대하므로 `VARCHAR` DB 컬럼과 일치해 검증을 통과한다. 동등한 대안으로 `@JdbcTypeCode(SqlTypes.VARCHAR)`가 있으나, **이 프로젝트의 확립된 관례는 `columnDefinition`**이므로 그것으로 통일한다.

- **엔티티 표준 형태** (`length` + `columnDefinition` 병기):

```java
@Column(name = "category", length = 20, columnDefinition = "VARCHAR(20)")
private String category;
```

- **`length` / `columnDefinition`의 `n` 값**: 가장 긴 enum 상수 이름이 들어갈 길이로 정합니다(대부분 `20`으로 충분, 더 긴 상수는 `50`). **일괄 고정값이 아니라 실제 상수 길이에 맞춥니다** — 예: `Order.order_status`는 `20`, `Order.order_method`는 값이 길어 `50`. `length`와 `columnDefinition`의 숫자는 서로 일치시킵니다.
- **DDL 표준 형태** (`schema.sql`/`alter.sql`): 네이티브 `ENUM(...)`이 아니라 `VARCHAR(n)` + **주석으로 허용값 나열**. 엔티티의 `columnDefinition` 숫자와 일치시킵니다.

```sql
-- 올바름: VARCHAR + 허용값 주석
category VARCHAR(20)  COMMENT '분류 (PAYMENT, LOGIN, ORDER, RESERVATION, UI, PERFORMANCE, ETC / 미분류 시 NULL)',

-- 금지: 네이티브 ENUM 타입
category ENUM('payment','login','order','reservation','ui','performance','etc'),
```

- **정합성 책임**: 엔티티 코드 컬럼을 추가/변경할 때 `@Column`에 `columnDefinition = "VARCHAR(n)"`가 있는지 확인하고, `schema.sql`/`alter.sql`의 컬럼 타입·`n`·nullable을 엔티티와 일치시킵니다.
- **`ddl-auto=validate`를 낮추지 않습니다**: 매핑 오류를 피하려고 `validate`를 `none`/`update`로 바꾸지 않습니다 — 검증 게이트는 그대로 두고 매핑을 정렬합니다.

reference 구현: `backend/infrastructure/jpa/src/main/java/com/tastyhouse/infrastructure/jpa/bug/persistence/BugReportJpaEntity.java` → `category`(`status`/`category`/`priority`/`platform` 모두 `String` + `columnDefinition = "VARCHAR(20)"`), `order` 도메인의 `order_status`(`VARCHAR(20)`)·`order_method`(`VARCHAR(50)`).

## JpaRepository 메서드 선언 금지 규칙 (조건 있는 조회는 QueryDSL 어댑터가 소유)

**`infrastructure:jpa`의 `XxxJpaRepository`에는 메서드를 선언하지 않는다.** 파생 쿼리(`findByUsername`)·`@Query`·`@Modifying` 전부 금지이고, `JpaRepository<E, Long>`의 상속 메서드(`findById`·`save`·`saveAll`·`delete`·`deleteAll`·`existsById`·`findAll`)만 쓴다. 과거에는 57개 리포지토리가 116개 메서드를 선언해, 같은 조건(`deleted = false`, `shopId` 필터)이 "메서드 이름"과 "QueryDSL" 두 문법으로 갈라져 있었다.

조건 있는 조회·삭제를 어디에 둘지는 그 조회의 쓰임으로 정한다.

| 쓰임 | 위치 | 예 |
|---|---|---|
| 도메인 모델을 반환하거나, 명령 경로·도메인 서비스의 불변식 검증에 쓰인다 | 그 리포지토리를 쓰는 `XxxPersistenceAdapter`가 `JPAQueryFactory`로 | `AdminPersistenceAdapter#findByUsername`(인증 로드), `#existsByUsername`(`AdminCreateService` 중복검사) |
| 조회 유스케이스가 원시값·투영을 돌려준다 | `..query..`의 `XxxQueryAdapter` + `port.out`의 `{Ctx}QueryPort` | `AdminQueryAdapter#existsByUsername`(아이디 중복확인 API) |

- **QueryAdapter로 일원화하지 않는 이유**: `..query..`는 domain을 볼 수 없고(`queryShouldNotDependOnDomain`), persistence → query 의존은 금지이며(`persistenceShouldNotDependOnQuery`), CommandService는 QueryPort를 주입하지 못한다(`commandServicesShouldNotDependOnQueryPorts`). 그래서 같은 행을 읽는 메서드가 write 포트와 QueryPort에 하나씩 있을 수 있다(목적이 다르므로 허용 — [write 포트 잔류 판정 기준](ports-cqrs.md#write-포트-잔류-판정-기준-domain-repository에-남길-조회의-경계)).
- **변환 시 의미를 보존한다** — 파생 `Optional findBy`는 `fetchOne`(다건이면 예외로 같은 의미), `findFirst…`만 `fetchFirst`. 파생 `deleteBy…`는 bulk delete가 아니라 `fetch()` 후 `jpaRepository.deleteAll(rows)`(로드 후 `em.remove`). `@Modifying(flushAutomatically, clearAutomatically)`는 `entityManager.flush()` → `queryFactory.delete(..).execute()` → `entityManager.clear()`. `In(Collection)`은 빈 입력이면 쿼리 없이 빈 결과.
- **대가**: 파생 쿼리는 부팅 때 검증됐지만 QueryDSL은 실행 시점에만 검증된다. 조건을 고치면 해당 엔드포인트를 한 번 호출해 확인한다.
- **상속 메서드 `flush()` 호출은 허용된다** — 선언 금지 규칙은 메서드 **선언**만 막는다. flush만 필요하면 `jpaRepository.flush()`를 쓴다. 리포지토리 프록시를 거치므로 예외가 Spring 예외로 번역된다(`ReservationSlotPersistenceAdapter#saveImmediately`가 이 방식을 쓴다).
- **`EntityManager`는 생성자 주입으로 받는다** — `clear()`·`createNativeQuery`처럼 `JpaRepository`에 대응 메서드가 없을 때만 쓰고, `@PersistenceContext` 필드 주입 대신 `private final EntityManager entityManager`를 생성자로 받는다(Spring이 주는 것은 트랜잭션 바인딩 shared proxy라 `final` 보관이 안전하다). 가드는 jpa `LayerRulesTest#entityManagerShouldBeConstructorInjected`.
- **가드**: jpa `LayerRulesTest#jpaRepositoriesShouldNotDeclareMethods`(Spring Data `Repository`를 상속한 인터페이스의 선언 메서드 0개) + `#jpaRepositoriesExist`(≥123 — notice JPA 쓰기·조회가 MyBatis 구현과 공존한다). 근거와 의미 보존 규칙 상세는 `infrastructure/jpa/AGENTS.md`의 `## 봉인·가드 목록`.

## QueryDSL 동적 where 조건 조립 규칙 (`BooleanBuilder` 대신 `BooleanExpression` varargs 헬퍼)

`infrastructure:jpa`의 `*PersistenceAdapter.java`·`*QueryAdapter.java`에서 **동적 검색(필터가 null이면 조건 무시)을 하는 where 조건은 `BooleanBuilder` + `if`문이 아니라, `private BooleanExpression xxxEq(arg)` 헬퍼(arg가 null이면 null 반환) + `.where(가변인자)`로 조립합니다.** QueryDSL이 `.where(...)`에 전달된 null 인자를 자동으로 무시하는 것을 이용한 동적 쿼리 관용구입니다.

- **왜 통일하는가**: 전수 조사 결과 동적 검색 리포지토리 11개 중 9개가 이미 `BooleanExpression` varargs 헬퍼 패턴이었고, `OrderPersistenceAdapter`·`ShopPersistenceAdapter` 2개만 `BooleanBuilder` + `if`문(명령형·장황)을 쓰고 있었습니다. 같은 목적(동적 where)을 서로 다른 스타일로 구현하면 파일마다 읽는 방식이 달라지므로, 다수파 패턴으로 통일합니다.
- **정적 고정 조건**(필터링 대상이 아닌 조건, 예: `deleted.isFalse()`)은 헬퍼 없이 `.where(...)`에 인라인으로 둡니다.
- **`BooleanBuilder` 예외 허용 범위**: OR 조합·복잡한 그룹핑처럼 varargs `.where(...)`(AND만 지원)로 표현 불가능한 경우에만 예외적으로 쓰고, 그 이유는 [`infrastructure/jpa/AGENTS.md`의 봉인·가드 목록](../../infrastructure/jpa/AGENTS.md#봉인가드-목록)에 역참조 앵커 3요소(파일 경로·코드 요소명·취지)로 적습니다([java 주석 금지 규칙](code-style.md#java-주석-금지-규칙-설계-근거는-agentsmddocsdomain이-소유한다)).
- **선행 데이터 계산은 대상 아님**: 서브쿼리로 ID 집합을 먼저 계산해 교집합하는 등 where 조립이 아닌 로직은 이 규칙과 무관합니다. 계산된 집합을 최종 where에 넣을 때만 `xxxIn(Set<Long>)` 헬퍼를 씁니다.

```java
// 권장 — BooleanExpression 헬퍼 + varargs where
queryFactory.selectFrom(noticeJpaEntity)
    .where(
        noticeJpaEntity.deleted.isFalse(),  // 정적 고정 조건은 인라인
        titleContains(condition.title()),   // 동적 조건은 헬퍼로
        visibleEq(condition.visible())
    )
    .fetch();

private BooleanExpression titleContains(String title) {
    return StringUtils.hasText(title) ? noticeJpaEntity.title.containsIgnoreCase(title) : null;
}
```

```java
// 지양 — BooleanBuilder + if
BooleanBuilder where = new BooleanBuilder();
if (condition.title() != null) { where.and(noticeJpaEntity.title.containsIgnoreCase(condition.title())); }
```

reference 구현: `infrastructure:jpa`의 `notice/query/NoticeJpaQueryAdapter`(`titleContains`/`contentContains`/`visibleEq` 헬퍼 + varargs `.where(...)`), `order/query/OrderQueryAdapter`, `shop/query/ShopMediaQueryAdapter`·`ShopSearchQueryAdapter`(과거 `ShopPersistenceAdapter`의 `BooleanBuilder`였다가 통일 — 그때의 `ShopQueryAdapter` 헬퍼는 large-class-split 덩어리 02에서 `ShopMediaQueryAdapter`로 옮겨졌다). 상세 예시는 `infrastructure/jpa/AGENTS.md` 참고.

## QueryDSL 조회 종결 형태 규칙 (`selectFrom` 엔티티 로드 · `selectOne` 존재 확인)

**`selectFrom(x)`와 `selectOne()`은 용도가 다르므로 둘 다 쓴다.** `selectFrom(x)`는 엔티티를 로드하고, `selectOne()`은 행이 있는지만 본다(`select 1 … limit 1`). 통일한 것은 두 함수 중 하나가 아니라 **같은 용도 안에서의 코드 모양**이다. 과거에는 단건 조회를 `Optional.ofNullable(queryFactory …)`로 감싸는 곳과 지역 변수로 받는 곳이 섞여 있었고, 존재 확인도 인라인 `!= null`·지역 변수(`found`/`result`)·`count() > 0` 세 가지였다.

| 항목 | before | after |
|---|---|---|
| 단일 소스 엔티티 로드 | `selectFrom(x)` | 그대로. `select(x).from(x)`는 쓰지 않는다. 다중 소스 theta join(`from(a, b, c)` — `ProductPricePersistenceAdapter#findAllOfActiveProductsByShopId`)만 `select(x).from(...)`을 쓴다 |
| 단건 → `Optional` | `Optional.ofNullable(queryFactory …fetchOne())` 인라인 40곳 / 지역 변수 69곳 | **지역 변수로 받은 뒤 `return Optional.ofNullable(var)…`**. 변수명은 JpaEntity면 `entity`, 투영·스칼라면 `result`(의미 있는 이름이 이미 있으면 유지). `queryFactory`로 시작하는 체인이 대상이며, 헬퍼 쿼리 빌더(`selectPayment()` 등)로 시작하는 4곳은 대상 밖이다 |
| 존재 확인 | 인라인 29곳 / 지역 변수 18곳 / `count() > 0` 1곳 | **`return queryFactory.selectOne().from(x).where(…).fetchFirst() != null;` 한 문장**. `count() > 0`은 전 행을 집계하므로 쓰지 않는다 |
| `selectOne()` 종결 | `fetchFirst()` | `fetchFirst()`만. `fetchOne()`은 2건 이상이면 예외라 존재 확인에 맞지 않는다 |
| 서브쿼리 `JPAExpressions.selectOne()…exists()` | 13곳 | **변경 없음 — 이 규칙의 대상이 아니다**(where 절 안의 존재 조건) |
| 동작 | — | 변경 없음. `MemberFollowPersistenceAdapter#existsByFollowerIdAndFollowingId`만 SQL이 `count(*)`에서 `select 1 … limit 1`로 바뀌었고 반환 의미는 같다 |

```java
// 엔티티 로드
AdminJpaEntity entity = queryFactory
    .selectFrom(adminJpaEntity)
    .where(adminJpaEntity.username.eq(username))
    .fetchOne();
return Optional.ofNullable(entity).map(AdminMapper::toDomain);

// 존재 확인
return queryFactory
    .selectOne()
    .from(adminJpaEntity)
    .where(adminJpaEntity.username.eq(username))
    .fetchFirst() != null;
```

- **`fetchOne`과 `fetchFirst`의 선택은 이 규칙의 대상이 아니다.** 단건 조회에서 2건 이상일 때 실패시킬지(`fetchOne`) 첫 건을 쓸지(`fetchFirst`)는 메서드마다 봉인된 결정이다(`infrastructure/jpa/AGENTS.md`의 `OrderQueryAdapter#findPayment` 등). 모양을 바꿀 때 종결 메서드는 글자 그대로 둔다.
- **가드**: `backend/infrastructure/jpa/src/test/java/com/tastyhouse/infrastructure/jpa/architecture/QueryFetchShapeConventionTest.java`가 main 소스를 스캔한다. 상세와 강제 범위는 `infrastructure/jpa/AGENTS.md`의 `## 봉인·가드 목록`.

## 도메인 모델 / JPA 엔티티 분리 규칙 (선별 적용, persistence는 `infrastructure-module`로)

> 제목은 다른 문서들이 이 앵커(`#도메인-모델--jpa-엔티티-분리-규칙-선별-적용-persistence는-infrastructure-module로`)를 링크하므로 남겨 둔 이름이다. 지금 이 규칙은 전 도메인에 적용되고(선별이 아니다), 제목의 `infrastructure-module`은 **`infrastructure:jpa`**(경로 `infrastructure/jpa/`)다.

**도메인 모델은 순수 POJO로 두고 JPA 엔티티와 분리하며, JPA 어댑터는 `infrastructure:jpa`가 소유한다.** 클래스 수준(POJO화)과 모듈 수준(어댑터 분리)을 함께 적용해 "도메인은 JPA 구현을 모른다"를 빌드 그래프로 강제한다.

```
Service → XxxLoadPort·XxxSavePort(도메인 타입) ← jpa XxxPersistenceAdapter (XxxMapper: JpaEntity ↔ Domain)
```

- **persistence domain 재허용 — 쓰기 어댑터는 도메인 모델을 직접 다룬다**: `infrastructure/jpa/build.gradle`은 `implementation project(':domain')` + `implementation project(':application-core')`다. **`api`가 아니라 `implementation`**이라 domain이 앱 컴파일 클래스패스로 새지 않는다(presentation domain 절단 유지). 서비스는 `application/<ctx>/port/out/write/`의 `XxxLoadPort`·`XxxSavePort`를 주입하고, 그 구현은 jpa `<ctx>/persistence/XxxPersistenceAdapter`(`@Repository`, 모듈 스캔)다. 한 어댑터가 인터페이스 여럿을 구현할 수 있다(`ShopDeliveryTipRegionLoadPort`도 `port/out/write/`에 있다).
  - **도메인 ↔ 엔티티 사이에 State 계층을 두지 않는다**: 도메인을 State record로 바꿔 넘기고 persistence가 그 record만 보게 하면, 애그리거트 하나를 저장하려고 State·StatePort·Store·StateMapper·StatePortImpl 5개 파일을 거치고 변환이 두 번 일어난다. 얻는 것은 "persistence가 domain을 모른다"는 격리지만, persistence는 원래 도메인 포트의 어댑터라 domain을 아는 것이 자연스러운 방향이고(의존이 안쪽을 향한다) `implementation` 의존만으로 앱 쪽 절단은 유지된다([결정 0031](../../infrastructure/jpa/AGENTS.md#decision-0031)).
  - **읽기 경로는 domain-free다** — 읽기 계약(`port/out`의 `*Result`·`*SearchCondition`)과 조회 DAO(`infrastructure..query..`)는 domain을 모른다.
  - **엔티티의 `String` 컬럼·`*Embeddable` 5종**: 조회 DAO가 그 컬럼 path를 투영하므로 엔티티 필드를 enum·domain VO로 두지 않는다(위 [enum ↔ DB 컬럼 매핑 규칙](#enum--db-컬럼-매핑-규칙-엔티티-enum-컬럼은-string-필드--columncolumndefinition--varcharn)). 그래서 String ↔ enum(`valueOf`/`name()`)과 도메인 VO ↔ `*Embeddable` 변환은 jpa `XxxMapper`가 맡는다. Embeddable 없이 평탄 컬럼으로 저장되는 VO(`AdminDong` 경계·중심, 배달 폴리곤 모양·중심)는 도메인 VO ↔ 평탄 컬럼(`GeoPolygonTextCodec` 포함)으로 직접 매핑하고, `AdminDongMapper`가 bbox min/max를 계산한다.
  - **예외 위치**: `OptimisticLockConflictException`(`application/shared/port/out/`)은 `ReservationSlotPersistenceAdapter`가 번역하고, 존재하지 않는 id 저장 같은 프로그래밍 오류는 `IllegalStateException`이다.
  - **가드**: jpa `LayerRulesTest#queryShouldNotDependOnDomain`(`com.tastyhouse.infrastructure..query..`와 봉인 조회 어댑터 3개 `SEALED_PERSISTENCE_TO_QUERY`가 domain에 의존하지 않는다) · application `LayerRulesTest#queryServicesShouldNotDependOnWritePorts`(대상 `port.out.write`) · `#readContractsShouldBeFrameworkFree`(`port.out.write` 제외) · `#writePortsShouldOnlyDependOnDomainAndPortOut`(`java..`·`com.tastyhouse.domain..`·`application..port.out..`만 허용) · `RuleAnchorTest`의 write 포트 anchor. 매퍼 테스트는 jpa `<ctx>/persistence/XxxMapperTest`(Domain→Entity / Entity→Domain 두 방향)다.
  - 참고 구현: `backend/application-core/src/main/java/com/tastyhouse/application/banner/port/out/write/{BannerLoadPort,BannerSavePort}.java` · `backend/infrastructure/jpa/src/main/java/com/tastyhouse/infrastructure/jpa/banner/persistence/{BannerPersistenceAdapter,BannerMapper}.java`(구현 1개 기본형).
- **모듈 경계**: 실행 앱 → `application-core`·`{앱}-application` `implementation`, `infrastructure:persistence` `runtimeOnly`(jpa·mysql 조립). 읽기 계약(`{Ctx}QueryPort` + Result + SearchCondition)은 `application-core`가 전부 소유한다. **`infrastructure:jpa` → `domain` `implementation` + `application-core` `implementation`**(DAO가 읽기 포트를, `XxxPersistenceAdapter`가 `port/out/write`의 `XxxLoadPort`·`XxxSavePort`를 구현). api 모듈은 **`com.tastyhouse.infrastructure..`를 전혀 import하지 않는다** — 컨트롤러는 UseCase를, 서비스는 `com.tastyhouse.application..port.out`의 `{Ctx}QueryPort` 인터페이스를 주입한다. `com.tastyhouse.infrastructure..` 전체와 QueryDSL 의존은 ArchUnit으로 금지돼 있다(아래 [api 모듈 QueryDSL·infra 전면 금지 규칙](api-layer.md#api-모듈-querydslinfra-전면-금지-규칙-archunit-강제--챕터-04로-완료)).
- **domain은 JPA뿐 아니라 QueryDSL·spring-tx까지 없는 완전 프레임워크-프리 모듈이다**: production 의존이 **하나도 없으며**(Lombok도 쓰지 않아 접근자·생성자를 수기로 작성한다), `@Entity`/`JpaRepository`/`PersistenceAdapter`/`BaseEntity`/`QueryDslConfig`/`EntityManager`는 전부 `infrastructure:jpa`에 있다. `domain/build.gradle`에는 `spring-boot-starter-data-jpa`·`mysql-connector-j`·`querydsl-*`·`spring-tx`·`spring-orm`이 없다 — 조회 Result와 query DAO가 application·jpa 소유라 `com.querydsl.*`을 컴파일할 필요가 없고, domain 쪽 계산기·정책은 순수 POJO(`@Service`/`@Transactional` 미사용)라 스프링 트랜잭션 API도 필요 없다. 낙관적 락 충돌은 프레임워크-프리 `OptimisticLockConflictException`(`com.tastyhouse.application.shared.port.out`)으로 표현하고, 스프링 예외(`ObjectOptimisticLockingFailureException`) 번역은 jpa `PersistenceAdapter`가 담당한다.
  - **이 순수성은 빌드로 강제된다 (컴파일 게이트)**: 루트 `build.gradle`의 spring 주입 블록은 `configure(subprojects.findAll { it.name != 'domain' })`로 **domain을 제외**하고, domain은 바로 아래 `project(':domain')` 블록에서 `java` + `io.spring.dependency-management`(버전 고정만 하고 의존은 추가하지 않음)만 적용받는다. 그 결과 domain의 컴파일 클래스패스에 `org.springframework.*`가 아예 없어 **`import org.springframework.stereotype.Service;` 한 줄이 컴파일 에러**가 된다 — 순수성이 리뷰 규율이 아니라 빌드 게이트로 보장된다. `org.springframework.boot` 플러그인을 적용하지 않으므로 이 모듈에는 `bootJar` 태스크가 없고, 따라서 `bootJar { enabled = false }`를 쓰면 스크립트 평가 에러가 난다(다른 `java-library` 모듈과 다른 점).
  - **테스트도 spring-free**: `spring-boot-starter-test` 통째 대신 실제로 쓰는 `junit-jupiter`·`assertj-core`·`archunit-junit5`만 선언한다. domain 테스트는 전부 순수 단위 테스트(`@SpringBootTest`류 0건)라 스프링 테스트 컨텍스트가 필요 없고, starter를 두면 테스트 클래스패스로 spring이 되돌아와 순수성 검증이 무뎌진다. **domain에 `@SpringBootTest`를 추가해야 할 상황이면 그 테스트가 이 모듈에 있어야 하는지를 먼저 의심한다**(대개 `infrastructure:jpa` 소속이다).
  - **Lombok은 어느 모듈에도 쓰지 않는다**: lombok 의존과 루트 `lombok.config`가 없다. getter·생성자·`Logger` 필드는 전부 수기로 작성한다.
  - **ArchUnit 규칙(P2)과 상보적이다**: 컴파일 게이트는 "클래스패스에 없어서 못 쓴다"를, ArchUnit은 "클래스패스에 있어도 쓰면 안 된다"(예: 테스트 의존으로 들어온 타입, 모듈 간 의존 방향)를 각각 막는다. 둘 다 있어야 완전하다.
- **순수 도메인 모델**(domain `<ctx>/model/`): `jakarta`/`@Entity` 무의존. 신규 생성 `of(...)`와 DB 재구성 전용 `reconstitute(id, ..., createdAt, updatedAt)` 두 정적 팩토리만 공개하고, `reconstitute`는 인프라(jpa `XxxMapper`)만 호출한다(불변식 우회 방지). `id`는 미영속이면 null. getter는 수기로 작성한다(`boolean`은 `isXxx()`, 그 외는 `getXxx()`). **필드 가시성(mutable vs final)**: JPA `@Entity`는 프록시·리플렉션이 필드를 세팅해야 해 `final`을 못 붙이지만, 순수 도메인 모델은 그 제약이 없다. 따라서 **생성자(팩토리) 이후 재대입되지 않는 필드는 반드시 `final`로 선언**한다 — `id`뿐 아니라 `username`·`status` 같은 상태 필드도 상태전이 메서드로 실제 재대입되지 않으면 `final`로 둔다. 이는 (1) POJO화로 얻은 불변성 표현력을 실제로 살리고, (2) "이 필드는 생성 시점에 확정되고 이후 안 바뀐다"를 컴파일러가 강제하며, (3) IntelliJ의 `Field 'xxx' may be 'final'` 경고를 원천 차단한다. 상태전이가 있는 도메인이라도 전이 대상이 아닌 필드는 개별적으로 `final`을 적용한다(전이되는 필드만 non-final). reference: `admin` 도메인 `Admin`(update 경로가 없어 `id`+`username`·`password`·`name`·`role`·`status` 전 필드 `final`).
- **JPA 엔티티**(`infrastructure:jpa`, `com.tastyhouse.infrastructure.jpa.<도메인>.persistence.XxxJpaEntity`): DB 매핑 전용, 행위 없음. `BaseEntity`(`@MappedSuperclass`, `com.tastyhouse.infrastructure.jpa.shared.persistence.BaseEntity`) 상속. 신규 생성 `create(...)`·update 복사용 `applyChanges(...)`만 둔다. **DDL·`ddl-auto=validate` 무변경**(테이블/컬럼 동일 매핑).
- **`@Embedded` 대상은 jpa가 소유하는 `@Embeddable` record `XxxEmbeddable`이다**: domain VO(`PhoneNumber`·`ProductDiscountInfo`·`VerificationCode` 등)는 JPA와 무관한 순수 record이고 `@Embeddable`/`@Column`/`jakarta.persistence`를 import하지 않는다. 엔티티는 domain VO가 아니라 **jpa 소유 `XxxEmbeddable`**(엔티티와 같은 패키지, 공유분은 `shared/persistence/`)을 `@Embedded`한다 — `shared/persistence/PhoneNumberEmbeddable`·`shared/persistence/VerificationCodeEmbeddable`·`product/persistence/ProductDiscountInfoEmbeddable`·`order/persistence/OrderDeliveryDestinationEmbeddable`·`order/persistence/OrderScheduleEmbeddable`. 컬럼 매핑은 각 JpaEntity 쪽 `@Embedded` + `@AttributeOverride`(복수 필드는 `@AttributeOverrides`)로 선언하고(컴포넌트명이 domain VO와 같다), Embeddable 안의 enum·VO 컴포넌트도 원시 타입이다. jpa `XxxMapper`가 도메인 VO ↔ `XxxEmbeddable`을 변환한다(예: `OrderDeliveryDestination` ↔ `OrderDeliveryDestinationEmbeddable`). reference: `MemberJpaEntity`·`EventWinnerJpaEntity`·`SmsVerificationJpaEntity`의 `PhoneNumberEmbeddable` `@AttributeOverride(name="value", column=@Column(name="phone_number", nullable=false, length=11))`, `ProductJpaEntity`의 `ProductDiscountInfoEmbeddable` `@AttributeOverrides`.
- **`@Embedded` 대상은 반드시 Java `record`로 선언한다 (검증은 compact constructor)**: Hibernate 6의 `EmbeddableInstantiatorPojoStandard`는 `@Embedded` 값 객체를 인스턴스화할 때 (1) no-arg 생성자, (2) `@org.hibernate.annotations.Instantiator` 지정 생성자, (3) record의 canonical 생성자 중 하나를 요구한다. 일반 `class`로 두고 검증 로직이 든 단일/복수 인자 생성자만 제공하면 셋 다 해당이 없어 런타임에 `org.hibernate.InstantiationException: Unable to locate constructor for embeddable`이 발생한다(실제 장애 선례: `PhoneNumber`가 순수 POJO class로 전환되며 no-arg 생성자가 없어 카카오 로그인의 `MemberPersistenceAdapter.findById`에서 이 예외로 500 발생). `@Instantiator`는 `org.hibernate.annotations` import가 필요해 채택하지 않는다. 대신 JPA 3.1·Hibernate 6.0부터 공식 지원되는 **record를 canonical 생성자로 인스턴스화**하는 방식을 쓴다 — record는 벤더 의존 없이 이 요건을 만족하는 유일한 선택지다. 필드는 record 컴포넌트로 선언하고, 값 검증은 compact constructor(`public XxxVo { ... 검증 ... }`)에 둔다. `@AttributeOverride(name = "...")`의 `name`은 record 컴포넌트명과 정확히 일치해야 한다(예: `PhoneNumberEmbeddable(String value)` → `@AttributeOverride(name = "value", ...)`). 접근자·`equals`/`hashCode`는 record가 자동 생성하므로 따로 작성하지 않고, 접근자는 `getValue()`가 아닌 `value()`(record accessor)로 호출부를 통일한다. domain VO도 같은 형태(record + compact constructor)로 둔다.
  - **`toString()` 오버라이드를 남기지 않는다**: 이 프로젝트는 nullability 애노테이션(`@NotNull`/`@NonNull` 등)을 코드에 전혀 쓰지 않으므로, `Object.toString()`에 JetBrains 외부 애노테이션으로 걸린 `@NotNull` 계약을 애노테이션 없는 오버라이드로 덮으면 IntelliJ가 `Not annotated method overrides method annotated with @NotNull` 경고를 낸다(실제 선례: `PhoneNumber`를 record로 전환하며 값만 반환하던 `toString()`을 남겨 이 경고 발생). 경고를 없애려 `@NotNull`을 붙여 새 의존성(`org.jetbrains:annotations`)을 들이지 말고, **오버라이드 자체를 제거**한다 — record 기본 `toString()`(`Xxx[value=...]`)으로 충분하며, 값 추출은 아래대로 accessor로 한다.
  - **값 추출은 반드시 accessor(`value()`)로 한다 — `toString()`으로 값을 뽑지 않는다**: record 기본 `toString()`은 값이 아니라 `Xxx[value=...]`를 반환하므로 `getPhoneNumber().toString()` 같은 호출은 컴파일은 되지만 결과 문자열이 바뀌는 조용한 버그가 된다(실제 선례: `admin-api`의 회원 조회가 `member.getPhoneNumber().toString()`으로 응답 DTO에 번호를 넣고 있었음 → `.value()`로 교정). VO를 record로 전환할 때 `.getValue()`와 `.toString()` 두 패턴을 모두 grep해 `.value()`로 통일한다.
  - **컴포넌트 선언 순서는 반드시 이름 알파벳 오름차순으로 한다 (다중 컴포넌트 `XxxEmbeddable` 필수)**: Hibernate 6의 `Component#sortProperties()`는 embeddable 프로퍼티를 이름순으로 정렬하며, `isSimpleRecord()`(= 정렬 결과가 record 컴포넌트 순서와 일치)일 때만 정렬을 건너뛴다. 선언 순서가 알파벳순이 아니면 `ComponentType#deepCopy`가 **정렬된 순서**로 읽은 값 배열을 record canonical 생성자에 **선언 순서**대로 위치 기반 전달하므로 값이 엉뚱한 컴포넌트로 들어간다. 결과는 둘 중 하나이며 **후자가 더 위험**하다: (1) 타입이 다르면 런타임에 `Could not instantiate entity ... argument type mismatch`(`Cannot cast java.lang.String to java.lang.Integer` 등)로 500 — 실제 장애 선례: `OrderDeliveryDestination`의 선언 순서가 `roadAddress, lotAddress, detailAddress, adminDongId, latitude, longitude, distanceMeters`라 정렬 후 `lotAddress`(String)가 `distanceMeters`(Integer) 자리에 들어가 주문 생성(`POST /api/orders/v1`)이 전부 실패했다. (2) **타입이 같으면 예외 없이 값만 조용히 뒤바뀐다**(도로명↔지번 주소가 서로 바뀌어 저장되는 식). `@AttributeOverride(name = ...)`는 컴포넌트명으로 매칭되므로 순서를 바꿔도 **컬럼 매핑·DDL은 영향받지 않는다** — 다만 정적 팩토리의 `new` 호출 인자 순서는 반드시 함께 맞춘다(위치 기반이라 어긋나도 컴파일된다). 컴포넌트를 추가할 때도 알파벳 위치에 삽입한다. 이 규약은 jpa의 가드 테스트 `EmbeddedRecordComponentOrderTest`가 `@Entity`를 클래스패스 스캔해 전 대상을 자동 검증하므로 대상 목록을 수동 관리하지 않는다(1필드 record는 순서 문제가 없어 자동 통과). domain VO의 컴포넌트 순서는 Hibernate와 무관하지만, 위치 기반 `new` 호출이 많은 매퍼에서 같은 타입 뒤바뀜을 막는 것은 jpa `<ctx>/persistence/XxxMapperTest`(Domain→Entity / Entity→Domain 두 방향)다.
  reference 구현: domain `PhoneNumber`(1필드, `shared/vo/`)·`VerificationCode`(1필드, `shared/vo/` — 메일·SMS 인증이 공유, 정적 팩토리 `of`/`generate`)·`ProductDiscountInfo`(2필드, `product/vo/` — `discountPrice` < `discountRate`로 우연히 알파벳순이라 순서 문제가 드러나지 않았다)·`OrderDeliveryDestination`(7필드 혼합 타입, `order/vo/` — 알파벳순 규약이 실제 장애로 확립된 사례)와 각각의 jpa `XxxEmbeddable`.
- **매퍼**(`XxxMapper`, package-private, jpa `<ctx>/persistence/`): `toDomain(entity)`(재구성)·`toEntity(domain)`(신규)·`applyChanges(entity, domain)`(managed 엔티티 필드 복사)로 **엔티티 ↔ 도메인**을 한다. 도메인이 프레임워크-프리를 유지하도록 변환 책임을 infrastructure에 둔다. `reconstitute`를 부르는 "인프라"는 이 매퍼다. 엔티티 필드가 `String`·`XxxEmbeddable`이므로 enum `valueOf`/`name()`, VO `Xxx.of(...)`/`.value()`, Embeddable 변환을 이 매퍼가 함께 한다. `version`·`createdAt`·`updatedAt` 등은 `applyChanges`로 복사하지 않는다.
- **저장 시맨틱 — load-copy-save (merge 금지)**: `XxxPersistenceAdapter#save(domain)`은 id null이면 `XxxMapper.toEntity(domain)` insert, id 있으면 managed 엔티티를 PK로 조회 후 `XxxMapper.applyChanges(entity, domain)` 복사(동일 트랜잭션 1차 캐시 히트 — 추가 쿼리 없음). detached `save()`(merge)는 `@CreatedDate(updatable=false)` 감사 필드 파손·전 필드 UPDATE 문제로 금지.
- **명시적 save 규칙 (더티 체킹 상실 보완)**: 도메인 변경 후 **반드시 `xxxSavePort.save(domain)`를 호출**한다(`@Entity`처럼 자동 flush되지 않음). 누락 시 변경이 조용히 유실된다. 호출 책임은 트랜잭션을 여는 쪽에 있으므로, 변경을 수행한 지점이 유스케이스 서비스든 도메인 서비스(`application/<ctx>/service/`)든 그 안에서 write 포트의 `save`를 명시적으로 부른다.
- **Q타입 생성 위치**: `QXxxJpaEntity`는 `infrastructure:jpa`에서 생성된다. **`QXxxResult`(Result DTO의 Q타입)는 생성하지 않는다** — Result record는 QueryDSL을 모르는 `application-core`에 있어 `@QueryProjection`을 달지 않고, DAO는 `Projections.constructor(XxxResult.class, ...)`로 조립한다(리포 전체 `@QueryProjection` 선언 0건). 따라서 **QueryDSL 의존(`querydsl-jpa`·apt)과 querydsl sourceSets/generated 블록은 `infrastructure:jpa`에만 있고, domain과 application 모듈에는 `querydsl-*`가 없다.** 이 배치가 api 모듈로의 QueryDSL 전이 노출을 원천 차단하는 지점이기도 하다.
- **Spring 조립 — 스캔·전역 설정은 소유 모듈(infrastructure)이 선언**: `com.tastyhouse.infrastructure`는 **각 앱 부트스트랩의 중첩 `ModuleScanConfig`가 문자열로 스캔**하며(앱은 `runtimeOnly` 의존 선언과 그 스캔 목록만 갖는다), JPA 스캔(`@EnableJpaRepositories`/`@EntityScan`, `basePackageClasses` 타입 세이프 방식)과 **JPA Auditing(`@EnableJpaAuditing`)·트랜잭션 관리(`@EnableTransactionManagement`) 전역 설정은 jpa 자신의 `JpaModuleConfig`(패키지 루트)가 선언한다.** domain에는 JPA 설정이 없다 — domain은 infrastructure를 의존하지 않아 컴파일 타임에 그 패키지를 볼 수 없으므로, 엔티티·리포지토리를 소유한 모듈이 스스로 스캔·전역 설정을 선언하는 것이 응집도상 자연스럽고 Spring Boot 공식 권장(`basePackageClasses`)과도 일치한다.
- **도메인 서비스 빈 등록**: 도메인 서비스는 `@Service`를 달고, **쓰는 앱이 하나면 그 앱의 `{앱}-application` 모듈, 두 앱 이상이면 코어 `application-core`**에 둔다. 잘못 두면 컴파일이 실패하거나 코어 `LayerRulesTest#coreBeansShouldOnlyDependOnCoreVisibleTypes`가 잡는다. domain 모듈 클래스(`CupDepositPolicy`·`*Calculator` 등)처럼 애노테이션을 달 수 없는 빈만 `application-core`의 `application/shared/config/SharedBeanConfig` `@Bean`으로 둔다. 규칙은 위 [앱 모듈 경계 규칙](modules.md#앱-모듈-경계-규칙-앱-마커-제거--앱-소속은-gradle-모듈이-표현한다).
- **앱 부트스트랩에 `scanBasePackages`를 두지 않는다**: domain에는 `@Component`/`@Service`/`@Configuration`이 **0건**이라 스캔할 대상이 없다. 앱 부트스트랩에는 `@SpringBootApplication`의 기본 스캔(앱 자신의 패키지)과 중첩 `ApplicationLayerScanConfig`·`ModuleScanConfig` 두 스캔만 있다(아래 [컴포지션 루트 규칙](modules.md#컴포지션-루트-규칙-조립은-실행-앱-모듈의-것--챕터-03)).
  - **예외 — 포트 구현이 일부 앱에만 있으면 등록도 그 범위로 한정한다**: 서비스 생성자가 요구하는 아웃바운드 포트의 구현이 일부 앱에만 존재하면, 그 서비스도 해당 앱 모듈에 둔다. `MailVerificationService`(`MailSenderPort`)·`SmsVerificationService`(`SmsSenderPort`)와 그들이 쓰는 web 전용 포트는 `web-application`에 있으므로 다른 앱의 빈은 그 포트를 컴파일 단계에서 볼 수 없다. `PgPaymentGatewayRouter`(`PgProviderGatewayPort`)는 web·admin·batch 세 앱이 구현을 가지므로 코어에 있고, 구현이 없는 ceo에서는 `List` 주입이라 빈 목록으로 생성된다. `FileUploadService`·`PaymentConfirmationService`는 코어 `application-core`에 있고(`FileStoragePort`·결제 확인 포트는 4개 앱 전부가 구현을 가진다), `PaymentCancellationService`는 `web-application`에 있다. 예외의 조건은 "일부 앱에만 있음"이지 "외부 연동 포트임"이 아니다.
  - **벤더 모듈·조립 모듈에 이 등록을 두지 않는다** — 벤더(`javamail`·`aws-ses` / `solapi`·`aws-sns` / `tosspayments`)에 두면 벤더마다 같은 등록이 중복되고, 조립 모듈은 코드가 없는 스타터다. 벤더는 그 조립 주체를 의존하지 않으며, 채널 값(`mail.sender-address` 등)은 프로퍼티 키로만 읽는다(순환 회피). 등록이 발송 포트 빈을 무조건 요구하면 발송 기능이 없는 admin·ceo·batch까지 메일·SMS 어댑터를 들여와야 하므로, 서비스를 web 전용 모듈에 둔다. `@ConditionalOnBean(MailSenderPort.class)`로 등록 범위를 정하는 대안은 쓰지 않는다(사용자 `@Configuration` 사이의 등록 순서에 결과가 좌우되어 조용히 빈이 빠질 수 있다). 도메인 이벤트 리스너는 코어 `application-core`의 `com.tastyhouse.application.<ctx>.listener`에 있다. **포트 구현이 여러 개 공존해야 하면 라우터를 둔다**(`application-core`의 `PgPaymentGatewayRouter`가 `List<PgProviderGatewayPort>`를 받는다 — 위 [공존형 채널 — PG 라우터](modules.md#공존형-채널--pg-라우터-infrastructurepg) 참고).

## 낙관적 락 재시도 배치 규칙 (재시도 루프는 트랜잭션 경계 **밖**, 별도 Executor 빈)

**동시성 경합(낙관적 락 `@Version`·유니크 제약 충돌)을 재시도해야 하는 명령은, 재시도 루프를 트랜잭션 안에 두지 않고 "재시도 루프(비트랜잭션) → 트랜잭션 경계 빈 → 도메인 서비스" 3단으로 분리합니다.** 재시도는 매 시도가 **새 트랜잭션**이어야 의미가 있는데, 같은 빈의 메서드를 호출하면 Spring 프록시를 거치지 않아(self-invocation) `@Transactional`이 적용되지 않고, 첫 시도에서 rollback-only로 표시된 트랜잭션을 그대로 재사용해 재시도가 무의미해집니다. 또한 도메인 서비스는 순수 POJO(패턴 1)라 `@Transactional`을 가질 수 없으므로, 트랜잭션 경계를 담당하는 얇은 빈이 별도로 필요합니다.

- **3단 구조와 각 층의 책임**:
  1. **`{도메인}CommandService`** (소비 모듈, `@Transactional` **없음**) — 재시도 루프(`MAX_RETRY`)와 경합 예외 판별만. 재시도 소진 시 도메인 의미의 실패로 변환(예: `RESERVATION_SLOT_FULL`).
  2. **`{도메인}{동작}Executor`** (소비 모듈, `@Component` + `@Transactional`) — 한 번의 시도를 독립 트랜잭션으로 감싸는 얇은 위임. 비즈니스 로직을 갖지 않습니다. 메서드는 `*InNewTx`로 짓고 전파 속성은 `REQUIRED`이므로, **호출자(1층)는 트랜잭션 밖이어야 합니다** — `application-core`의 `ExecutorCallerTransactionRulesTest`가 `*InNewTx` 호출자의 `@Transactional`을 금지합니다.
  3. **도메인 서비스** (domain, 순수 POJO) — 불변식 본체. 경합을 **재시도하지 않고**, 충돌이 커밋 전에 드러나도록 `saveImmediately`로 노출만 시킵니다.
- **경합 예외 판별**: 프레임워크-프리 `OptimisticLockConflictException`(기존 행 동시 update — infra 어댑터가 `ObjectOptimisticLockingFailureException`을 catch해 번역)과 `UniqueConstraintConflictException`(신규 행 동시 insert 시 유니크 충돌 — 같은 어댑터가 `DataIntegrityViolationException`을 catch해 번역) 두 가지가 재시도 후보입니다. 둘 다 `application/shared/port/out/`의 포트 예외이므로 application은 Spring DAO 예외를 모른다([영속 포트 기술 중립 규칙](ports-cqrs.md#영속-포트-기술-중립-규칙-포트는-jpamybatis-어느-쪽으로도-구현될-수-있어야-한다)). **재시도는 다시 시도하면 결과가 달라질 수 있을 때(예약 정원)만 합니다.** 충돌 자체가 확정 사실이면(결제 생성의 주문당 1결제 — 다시 시도해도 같은 UNIQUE에 걸림) 재시도 없이 비즈니스 코드로 번역합니다 — 예: `backend/application-core/src/main/java/com/tastyhouse/application/payment/service/PaymentConfirmationService.java` → `open`이 `UniqueConstraintConflictException`을 `PAYMENT_ALREADY_IN_PROGRESS`(409)로 번역([결정 0096](../../../docs/domain/payment.md#decision-0096)). 가입의 아이디 충돌도 같습니다 — `MemberRegistrationService`가 `UsernameConflictException`을 `MEMBER_USERNAME_DUPLICATED`(409)로 번역합니다. 비즈니스 예외(정원 마감·중복·약관 미동의 등)는 재시도하지 않고 즉시 전파합니다 — 재시도해도 결과가 같으므로 지연만 늘어납니다.
- **커밋 전 노출이 필수**: 충돌이 트랜잭션 커밋 시점에야 터지면 이미 루프를 벗어나 재시도 루프가 잡을 수 없습니다. 그래서 경합 지점의 write 포트에 `saveImmediately`를 두어 **메서드 내부에서** 충돌을 유발합니다(일반 `save`와 구분되는 존재 이유). 충돌 노출이 아니라 쓰기 순서를 지키려고 쓰는 곳도 있습니다(대표번호·기본 배송지 — 아래 [경합 값 쓰기 규칙](#경합-값-쓰기-규칙-읽고-판정한-뒤-쓰는-값은-잠금조건부-updateversion-중-하나를-거친다)의 "여러 행 중 하나만" 항목).
- **응답 조립은 재조회로**: CommandService가 트랜잭션을 열지 않으므로 명령 결과를 그대로 응답에 쓸 수 없습니다. 명령은 식별자(`Long`)만 반환하고, 컨트롤러가 커밋 완료 후 `{도메인}QueryService`로 재조회해 Response를 조립합니다(CQRS 분리와도 일관 — 응답 조립은 QueryService 책임).

reference 구현: `reservation` 도메인 — `backend/web-application/src/main/java/com/tastyhouse/application/reservation/service/ReservationCreateService.java` → `createReservation`(재시도 루프, 트랜잭션 없음) → 같은 패키지의 `ReservationBookingExecutor#bookInNewTx`(`@Transactional`) → 같은 패키지의 `ReservationBookingService#book`(정원 차감 + 예약 저장 원자 연산, `slotSavePort.saveImmediately`로 충돌 노출), 예외 번역은 `backend/infrastructure/jpa/src/main/java/com/tastyhouse/infrastructure/jpa/reservation/persistence/ReservationSlotPersistenceAdapter.java`의 `saveImmediately`. 이 프로젝트에서 재시도 루프를 가진 유일한 경로입니다.

## 경합 값 쓰기 규칙 (읽고 판정한 뒤 쓰는 값은 잠금·조건부 UPDATE·`@Version` 중 하나를 거친다)

**여러 요청이 동시에 바꿀 수 있는 값을 읽어서 판정한 뒤 덮어쓰는 코드는 아래 세 방식 중 하나를 거친다.** 잠금 없이 읽고 저장하면(read-modify-write) 읽기와 저장 사이에 커밋된 다른 요청의 변경이 조용히 덮인다. 오류가 나지 않으므로 사고가 난 뒤에야 알게 된다.

- **대상**: 잔액·수량·사용 여부·상태처럼 읽은 값으로 판정한 뒤 덮어쓰는 값. 영속 어댑터의 `save`는 바꾼 컬럼만이 아니라 **행의 모든 컬럼**을 쓰므로, 경합 값을 직접 바꾸지 않더라도 **같은 행을 저장하는 다른 경로도 대상**이다(예: 프로필 수정이 회원 행을 저장하면서 `member_status`를 옛 값으로 덮는다).
- **방식 선택표**:

| 상황 | 방식 | 이 저장소의 예 |
|---|---|---|
| 기본값. 기존 행을 읽어 판정하고 저장 | 비관적 락 `find…ForUpdate` | 포인트·쿠폰·결제·주문·예약·회원·상품(메뉴·옵션·옵션그룹·가격)·가게·점주 콘텐츠(공지·콘텐츠보드·주문안내·라이더 안내)·버그 신고·약관·가게 전화번호·리뷰·심사요청(이미지·채식·추천·매장가·배달권역·게시중단) |
| 외부 호출 전에 차례를 선점하거나, 도메인 모델 밖의 운영 컬럼을 씀 | 조건부 UPDATE(`save…If…`, 바뀐 행 수로 판정) | `PaymentSavePort#saveCancelClaimIfFree` |
| 충돌하면 처음부터 다시 시도하는 것이 자연스러움 | `@Version` + 재시도 | 예약 슬롯(위 [낙관적 락 재시도 배치 규칙](#낙관적-락-재시도-배치-규칙-재시도-루프는-트랜잭션-경계-밖-별도-executor-빈)) |
| 새 행의 중복을 막음 | UNIQUE 제약 + 예외 번역 | 쿠폰 발급, 결제 생성, 회원 가입(휴대폰 번호), 랭킹 경품 등록(등수) |

- **어댑터 작성법과 잠금 순서**는 여기 다시 쓰지 않는다 — `backend/infrastructure/jpa/AGENTS.md`의 "비관적 락은 로드 포트의 `find…ForUpdate`로 노출하고…" 항목이 소유한다.
- **가드 2종**:
  - `backend/application-core/src/test/java/com/tastyhouse/application/architecture/ContendedStateLockRulesTest.java` — `*ForUpdate` 조회가 있는 애그리거트(33개)를 저장하는 메서드는 같은 클래스 안에서 그 애그리거트의 `*ForUpdate`로 읽어야 하고, 잠그지 않는 조회로 같은 애그리거트를 읽으면 안 된다. 새 행만 저장하는 메서드(`INSERT_ONLY`)와 호출자가 잠근 객체를 받는 메서드(`CALLER_LOCKED`)는 봉인 목록으로 뺀다. 기준과 한계는 `backend/application-core/AGENTS.md`의 봉인·가드 목록.
  - `backend/infrastructure/jpa/src/test/java/com/tastyhouse/infrastructure/jpa/architecture/LayerRulesTest.java` → `forUpdateLoadsShouldAcquirePessimisticLock`·`reservationSlotShouldKeepVersion` — 이름이 `ForUpdate`인 어댑터 메서드가 실제로 `PESSIMISTIC_WRITE`로 잠그는지, 예약 슬롯의 `@Version`이 남아 있는지 본다.
- **새 경합 애그리거트를 만들 때**: 로드 포트에 `find…ForUpdate`를 추가하면 첫 가드의 등록 목록(`CONTENDED_AGGREGATES`)에도 넣어야 빌드가 통과한다. 잠금 조회 없이 읽고 저장하면 `unlockedReadModifySavesShouldBeClassified`가 실패한다. 잠금 조회를 만들거나, 조건을 만족하면 분류 목록(`UNLOCKED_READ_MODIFY_SAVES`)에 이유(`VERSIONED`·`PARENT_LOCKED`·`LAST_WRITE_WINS`)를 넣고 근거를 `backend/application-core/AGENTS.md`의 "잠금 조회가 없는 애그리거트는 이유를 분류한다" 절에 적는다. 이유별 조건도 그 절이 소유한다.
- **잠금 조회가 그 트랜잭션에서 그 행을 읽는 첫 조회여야 한다.** Hibernate는 이미 영속성 컨텍스트에 있는 엔티티를 `FOR UPDATE`로 다시 읽어도 값을 새로 채우지 않고 락만 건다. 먼저 일반 조회로 읽었다면 잠금을 기다린 뒤에도 옛 값을 저장한다.
  - **소유권 검사처럼 다른 클래스가 먼저 읽는 경우를 특히 확인한다.** 가드는 같은 클래스 안 호출만 따라가므로 잡지 못한다. 검사 쪽을 잠금 조회로 바꾸고 이름에 드러낸다(예: `ProductOptionGroupOwnershipValidator#loadOwnedOptionForUpdate`, `ShopOwnershipValidator#validateOwnershipForUpdate`).
  - 저장하지 않는 조회 메서드까지 잠그지 않는다. 공용 헬퍼를 통째로 바꾸지 말고, 저장 메서드가 부르는 잠금 헬퍼(`load…ForUpdate`)를 따로 둔다.
- **목록을 먼저 뽑고 건별로 저장하는 배치는 id만 넘긴다.** 건별 트랜잭션에서 잠금 조회로 다시 읽고 조건을 다시 판정한다. 조건이 풀렸거나 행이 없으면 저장하지 않고 건너뛴다(예: `ProductSoldOutReleaseExecutor`). 조건이 풀린 것을 도메인이 예외로 거절하면 건별 트랜잭션 밖의 루프에서 잡는다(예: `ReviewBlindSchedulerService`).
- **잠근 행의 값과 일반 조회로 센 개수를 섞어 판정하지 않는다.** 일반 조회는 트랜잭션 스냅샷(잠금을 기다리기 전의 상태)을 보므로, 앞 요청이 방금 바꾼 행이 개수에 옛 상태로 남는다. 개수에서는 잠근 대상을 빼고 나머지만 센다(예: `ProductLoadPort#countVisibleByShopIdExcluding`).
- **"여러 행 중 하나만" 규칙(현재 약관·기본 배송지·대표번호)은 묶음 전체를 한 번에 잠근다.** 바꿀 행과 지금 "하나"인 행만 잠그면, "하나"가 아직 없을 때(첫 배송지를 동시에 두 개 추가) 잠글 행이 없어 둘 다 통과한다. 그래서 묶음의 공통 부모 행을 트랜잭션의 첫 조회로 잠그고(배송지 → 회원 행 `MemberLoadPort#findByIdForUpdate`, 전화번호 → 가게 행 `ShopOwnershipValidator#validateOwnershipForUpdate`. 관리자 가게 수정은 역 조회 뒤에 가게를 잠그므로 번호 목록도 `findAllByShopIdForUpdate`로 읽는다), 부모 테이블이 없으면 같은 묶음의 행을 모두 id 순으로 잠근다(약관 → `PolicyDocumentLoadPort#findAllByTypeForUpdate`). 그 뒤 대상을 뺀 "하나"를 **모두** 내리고 대상을 올린다 — 이미 둘이 된 데이터도 다음 변경에서 하나로 정리된다. 무엇을 잠글지 알려고 먼저 읽는 값은 엔티티가 아니라 바뀌지 않는 값 하나만 읽는다(`PolicyDocumentLoadPort#findTypeById`·`ShopPhoneNumberLoadPort#findShopIdById`). 엔티티를 읽으면 옛 값이 영속성 컨텍스트에 남는다. 부모만 잠그는 애그리거트는 이유 분류 목록에 `PARENT_LOCKED`로 둔다(예: `MemberDeliveryAddress`). DB UNIQUE 제약은 잠금을 대신하지 못하고 안전망으로만 더한다. 더할 때는 내리는 행을 `saveImmediately`(삭제는 `deleteByIdImmediately`)로 먼저 반영한다. JPA가 UPDATE 순서를 보장하지 않기 때문이다(예: 대표번호 `uk_shop_phone_number_primary`, 기본 배송지 `uk_member_delivery_address_default`. 약관에는 두지 않았다).
- **여러 행을 잠그는 조회는 id 순으로 정렬해 잠그고, 반환은 잠그지 않는 짝 조회와 같은 순서로 되돌린다.** 호출자가 받은 순서대로 번호를 매기면(`ProductSortService`의 메뉴 순서), id 순 반환은 오류 없이 순서를 뒤섞는다. `ProductForUpdateOrderingIntegrationTest`가 상품·가격 조회의, `ShopMenuCollectionImageForUpdateOrderingIntegrationTest`가 메뉴모음컷 조회의 순서를 검사한다.

경위는 [결정 0115](../../AGENTS.md#decision-0115), 상품·가게·리뷰·심사요청·쿠폰·점주 콘텐츠·버그 신고와 "여러 행 중 하나만" 규칙(약관·배송지·전화번호)에 적용한 경위는 [결정 0117](../../AGENTS.md#decision-0117).

## 파생 캐시 컬럼 단일 writer 규칙 (원천 하나 · 쓰는 곳 하나)

**다른 테이블에서 계산할 수 있는 값을 읽기 편의로 복제해 둔 컬럼(파생 캐시)은 원천 하나와 쓰는 클래스 하나를 정한다.** 쓰는 곳이 여럿이면 한 곳이 원천을 거치지 않고 값을 덮어, 두 값이 오류 없이 어긋난다.

| 파생 캐시 | 원천 | 봉인 메서드 | 쓰는 클래스 |
|---|---|---|---|
| `PRODUCT.original_price` | `PRODUCT_PRICE` 중 `sort`(같으면 `id`)가 가장 작은 행의 `delivery_price` | `Product#syncOriginalPrice` · `Product#syncPrices` | `ProductBasePriceService` |
| `PRODUCT.rating` · `review_count` | 노출 중인 메뉴 평가의 집계 | `Product#updateReviewStats` | `ProductReviewStatsService` |
| `SHOP.rating` | 손님에게 보이는 리뷰(`is_hidden = 0`, `is_owner_only = 0`)의 `total_rating` 평균 | `ShopRatingSavePort#syncRating` · `#syncAllRatings` | `ShopReviewRatingEventListener`(가게 하나) · `ShopRatingRecalculationSchedulerService`(전체, 매일 04:30) |
| `SHOP.phone_number` | `SHOP_PHONE_NUMBER` 중 `is_primary = 1`인 행의 `phone_number`(번호가 없으면 NULL) | `Shop#changePhoneNumber` | `ShopPhoneNumberService` |

- **값을 바꾸려면 원천을 바꾼다.** 원천을 바꾼 트랜잭션에서 쓰는 클래스가 캐시를 맞춘다. 평점처럼 잠깐 늦어도 되는 값은 커밋 뒤 리스너가 맞춘다. 컬럼을 직접 바꾸는 도메인 메서드나 포트 메서드를 새로 만들지 않는다.
- **생성 시점은 예외다.** `Product.of`가 정가를 채우지만 `ProductRegistrationService#createProduct`가 같은 값으로 가격 행을 함께 만들어 일치한다.
- **가드**: `backend/application-core/src/test/java/com/tastyhouse/application/architecture/DerivedColumnWriterRulesTest.java`의 `WRITERS` 맵(봉인 메서드 → 허용 클래스). `derivedColumnWritersShouldBeSealed`가 다른 클래스의 호출을 막고, `sealedDerivedColumnWritersShouldExist`가 시그니처 변경이나 쓰이지 않는 항목을 잡는다. 새 파생 캐시를 만들면 이 맵과 위 표에 함께 추가한다.
- **포트로 쓰는 캐시는 엔티티 매핑에서 쓰기를 끈다.** `ShopJpaEntity.rating`은 `insertable = false, updatable = false`다. 일반 매핑이면 가게 정보를 저장할 때 읽어 둔 옛 값이 캐시를 덮는다.
- **한계**: 가드는 봉인한 도메인·포트 메서드 호출만 본다. QueryDSL bulk UPDATE나 SQL로 컬럼을 직접 바꾸는 코드는 잡지 못한다.

경위는 [결정 0120](../../AGENTS.md#decision-0120).
