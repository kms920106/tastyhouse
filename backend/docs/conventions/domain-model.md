# backend 컨벤션 — 도메인 모델·컨텍스트

> 다루는 범위: ID VO, 도메인 enum, 컨텍스트 경계, 크로스 컨텍스트 리스너, 소유권·승인·금칙어·요청 인덱스 같은 도메인 규칙.
> 이 문서는 [`backend/CLAUDE.md`](../../CLAUDE.md)의 라우팅 표에서 연결되는 상세판입니다. 다른 주제의 규칙은 같은 폴더의 다른 문서에 있습니다.

## ID VO(식별자 값 객체) 경계 규칙

도메인 식별자는 계층에 따라 `Long`과 `XxxId`(record VO)를 구분해서 사용합니다. 같은 코드베이스에서 도메인마다 이 규칙이 갈리면(예: `getMemberId()`가 도메인에 따라 `MemberId`를 반환하기도, `Long` FK를 반환하기도 하는 것처럼) 같은 메서드 이름이 다른 타입을 의미하게 되어 혼동과 버그를 유발합니다. 아래 표의 경계선을 기준으로 전 도메인에 동일하게 적용합니다.

| 계층 | ID 타입 | 비고 |
|---|---|---|
| HTTP 경계 (컨트롤러 `@PathVariable`/요청·응답 필드) | `Long` | `XxxId`는 api 모듈 밖(HTTP)으로 노출하지 않습니다 |
| application 서비스 | 입력은 `Long`(Command 필드), 여기서 `XxxId`로 승격 | `XxxId.of(long)` 정적 팩토리로 승격(`new` 직접 호출 금지) |
| domain 순수 계산기·정책(`<ctx>/model/` — domain에는 `service` 패키지가 없다) public 시그니처 | `XxxId` | 도메인 서비스에 넘기는 파라미터·반환도 동일 |
| write 포트 인터페이스 (`findById` 등) | `XxxId` | 서비스가 주입하는 `XxxLoadPort`·`XxxSavePort`는 `application/<ctx>/port/out/write/`에 있고, jpa `XxxPersistenceAdapter`가 같은 시그니처로 구현한다. `Long`으로의 언패킹은 JPA 호출 직전에 `.value()`로 한다 |
| 읽기 포트 계약(읽기 계약(`com.tastyhouse.application..port.out`)의 Result·`SearchCondition`) + `infrastructure:jpa` query DAO 구현 | `Long` | 표현 목적 조회는 도메인 모델을 거치지 않아 VO를 쓰지 않습니다(`SearchCondition` 필드도 `Long`). **ID가 아닌 단일값 VO(`Amount` 등)도 같습니다** — 아래 "단일값 VO" 참조 |
| 도메인 모델 내부 / 도메인 이벤트 | `XxxId` | **모든 애그리거트 간 FK에 예외 없이 적용**(정책 A) — 자기 자신의 PK(`Long id`, 재구성 전 신규 상태를 null로 표현하는 필드)는 대상이 아니며, `getXxxId()`가 이를 VO로 래핑해 노출합니다 |
| 엔티티 `@Id` 필드 | `Long` + `@GeneratedValue(IDENTITY)` | 유지 — VO로 바꾸지 않습니다(자기 PK는 이 규칙의 예외이며 혼동 방지 대상) |
| 엔티티 자기 ID getter | `getXxxId(): XxxId` | 내부 `Long id`를 VO로 래핑해 노출 |
| **엔티티 FK 필드(다른 애그리거트 참조)** | **raw `Long`** (`@Convert` 미사용) | 정책 B — 아래 "엔티티 FK는 raw `Long`" 절 참고 |
| 결과 DTO(result record)에서 id 추출 | `entity.getXxxId()` | `getId()`(Long)를 응답에 직접 노출하지 않습니다 |

### 엔티티 FK는 raw `Long`, 매퍼가 삼항 null 가드로 승격/언패킹 (정책 B)

**JPA 엔티티의 크로스-애그리거트 FK 필드는 `@Convert`로 VO에 매핑하지 않고 raw `Long`으로 둡니다.** 도메인 모델·write 포트·도메인 서비스는 이 규칙과 무관하게 `XxxId` VO를 유지합니다 — raw `Long`인 것은 JPA 엔티티뿐입니다.

**왜 엔티티 FK를 `@Convert`로 VO에 매핑하지 않는가(정책 A가 아니라 정책 B인 이유)**: 엔티티 FK를 VO로 매핑하면 QueryDSL이 그 필드에 대해 `NumberPath<Long>`이 아닌 VO 타입 path를 생성합니다. query DAO 계층은 항상 raw `Long`을 쓰므로(위 표), 그 컬럼을 다른 엔티티의 raw `Long` PK와 조인하거나 `Long`-typed Result 필드로 투영하는 코드가 컴파일되지 않아 문자열 필드명 기반 우회 유틸이 필요해집니다. 이 우회는 (1) 파라미터 바인딩 시 VO/Long 타입 불일치로 `QueryArgumentException`, (2) 투영 시 컨버터가 VO 인스턴스를 돌려줘 `Long`-typed Result 생성자와 불일치 — 이 두 번째 결함은 **해당 FK의 행이 실제로 존재할 때만** 터져 빈 테이블 테스트로는 잡히지 않습니다. 한 도메인의 FK를 VO로 바꾸면 그 컬럼을 조인하던 **다른 도메인**의 query DAO가 함께 깨지는 크로스 도메인 회귀도 생깁니다. 엔티티 FK를 raw `Long`으로 두면 이 세 결함 유형이 구조적으로 사라집니다 — QueryDSL이 애초에 VO path를 만들 일이 없기 때문입니다.

**VO ↔ raw 변환은 jpa `<ctx>/persistence/XxxMapper`(package-private — `toDomain(entity)`/`toEntity(domain)`/`applyChanges(entity, domain)`)가 삼항 null 가드 인라인으로 합니다.** `toDomain`에서는 `entity.getCeoId() == null ? null : CeoId.of(entity.getCeoId())`로 승격하고, `toEntity`/`applyChanges`에서는 `shop.getCeoId() == null ? null : shop.getCeoId().value()`로 언패킹합니다. `CeoId.of(entity.getCeoId())`처럼 null 가드 없이 직접 호출하지 않습니다. 공용 헬퍼(`IdMapping` 같은)는 두지 않습니다 — 표현식을 헬퍼로 바꾸면 동작이 달라질 수 있어 매퍼 테스트가 표현식 자체를 지키게 합니다. 참고 구현: `backend/infrastructure/jpa/src/main/java/com/tastyhouse/infrastructure/jpa/shop/persistence/ShopMapper.java`(nullable FK `ceoId`·`thumbnailImageFileId`·`trademarkImageFileId`).

- **이유**: 모든 `XxxId` VO는 compact constructor에서 null을 거부하는데, 일부 FK 컬럼은 nullable입니다(예: `Shop.ceo_id` — 점주 미배정, `BugReport.assignee_admin_id` — 미배정). 직접 호출하면 컴파일은 통과하고 **해당 FK가 실제로 null인 행을 읽을 때만** `IllegalArgumentException`으로 실패합니다 — 위와 같은 "행이 존재할 때만 터지는" 결함 유형입니다.
- **NOT NULL 컬럼에서도 예외 없이 null 가드를 둡니다.** "NOT NULL이면 직접 호출, nullable이면 가드"처럼 컬럼별로 형태를 나누지 않습니다 — 혼재하면 작성자·리뷰어가 매번 엔티티의 nullable 여부를 확인해야 하고, 위험한 직접 호출 형태가 흔해 보여 눈에 띄지 않게 됩니다.
- **언패킹 쪽 null 가드는 NOT NULL 컬럼에서도 죽은 코드가 아닙니다** — 도메인 모델이 아직 배정되지 않은 상태(예: 점주 미배정 `Shop`)를 null VO로 들고 있을 수 있으므로, `domain.getCeoId().value()`를 직접 호출하면 VO가 null일 때 NPE로 실패합니다.
- **매퍼 테스트**: jpa `<ctx>/persistence/XxxMapperTest`가 Domain→Entity(컬럼 값 단언)와 Entity→Domain(`ReflectionTestUtils.setField`로 id·감사 필드를 채운 엔티티)을 **두 방향 따로** 검증한다 — Entity를 거치면 id·`createdAt`·`updatedAt`이 사라지기 때문이다. 왕복 비교를 남긴다면 `ignoringFields("id", "createdAt", "updatedAt")`만 허용한다.

**단일값 VO도 읽기 계약에서는 경계 타입으로 내립니다.** 엔티티는 VO를 모르고 원시 타입만 가진다 — `PaymentJpaEntity.amount`는 `Integer` 필드이고 QueryDSL이 `NumberPath<Integer>`를 만들므로 DAO가 그대로 투영하며, 읽기 계약 `OrderPaymentResult.amount`도 `Integer`다. `Integer` ↔ `Amount` 변환은 jpa `payment/persistence/PaymentMapper`가 한다. `infrastructure:jpa`에 `AttributeConverter`·`@Convert`는 0건이다.

**query DAO의 Result record·SearchCondition도 raw `Long`을 예외 없이 씁니다.** `@Convert`가 투영해 주는 VO를 Result 필드 타입으로 삼지 않습니다(예: `MemberReferralResult.referrerId`는 `Long`). 도메인/write 포트로 값을 넘겨야 하는 소비 지점(예: 랭킹 도메인 포트 `MemberReviewCount.of(MemberId, ...)`)은 그 호출부에서 `MemberId.of(result.memberId())`로 승격합니다 — 승격 책임은 query 결과가 아니라 그 결과를 도메인 포트에 넘기는 어댑터가 집니다.

**`XxxId` VO 표준 형태** (`domain/src/main/java/com/tastyhouse/domain/<ctx>/vo/XxxId.java`):

```java
public record XxxId(Long value) {

    public XxxId {
        if (value == null || value <= 0) {
            throw new IllegalArgumentException("XxxId는 양수여야 합니다: " + value);
        }
    }

    public static XxxId of(Long value) {
        return new XxxId(value);
    }
}
```

- `Long → XxxId` 승격도 위 DTO 조립 규칙과 동일하게 `new XxxId(id)` 대신 `XxxId.of(id)`를 사용합니다. `new`는 `of()` 팩토리 내부에만 남습니다.
- **엔티티에는 `AttributeConverter`/`@Convert`를 두지 않습니다** — ID든 다른 값 객체든 엔티티는 원시 타입만 가집니다.

reference 구현: jpa `shop/persistence/ShopMapper`(nullable FK 3개를 포함한 대표 사례), `payment` 도메인의 `PaymentJpaEntity.orderId`(raw `Long`)·`amount`(`Integer`). VO 승격이 query 결과 소비 지점에서 이뤄지는 사례: `rank` 도메인의 `MemberReviewCountAdapter`(`MemberId.of(result.memberId())`).

## 도메인 enum 경계 규칙

도메인 enum(`com.tastyhouse.domain.<ctx>.model`의 `BannerType`·`EventStatus`·`FoodType` 등)은 **ID VO와 동일한 경계 원칙**을 따릅니다. HTTP 경계(컨트롤러 `@RequestParam`/Request 필드)는 `String`(다중값은 `List<String>`)으로 받고, application 서비스에서 도메인 enum으로 **승격**합니다. 이는 ID를 `Long`으로 받아 `XxxId.of()`로 승격하는 것과 대칭이며, "컨트롤러·Request record는 `com.tastyhouse.domain.*`(및 `com.tastyhouse.infrastructure.*`)를 import하지 않는다"는 상위 규칙(각 모듈 `AGENTS.md`)의 enum 케이스 구체화입니다. 컨트롤러가 도메인 enum을 직접 노출하면 API 계약이 도메인 모델에 결합되어, enum 상수 추가가 곧 공개 스키마 변경이 되고 어댑터가 도메인을 알게 되는 레이어 위반이 발생합니다.

**아웃바운드(강등) 방향 — api는 도메인 enum을 아예 만지지 않습니다.** 강등은 **읽기 계약을 채우는 쪽**(DAO 투영 또는 QueryService)이 하고, `*Result`는 표현 계층에 이미 `String`으로 도착합니다([결정 0025](../../AGENTS.md#decision-0025)).

| 항목 | 규칙 |
|---|---|
| `*Result`의 enum 필드 타입 | `String`(상수명) |
| 강등 위치 | 엔티티 필드 자체가 `String`이라 DAO는 `x.status`를 그대로 투영한다(남아 있는 `.stringValue()`는 결과가 같다). Java에서 Result를 만드는 QueryService는 `name()`으로 내린다 |
| 표시 문구(`getDescription`/`getDisplayName`) | Result에 **`{field}Description` / `{field}DisplayName` 컴포넌트를 그 필드 바로 뒤에** 두고, DAO는 라벨 슬롯에 `Expressions.nullExpression(String.class)`를 투영하며 **QueryService가 채운다** — `XxxEnum.valueOf(result.status()).getDescription()`을 Result의 wither(`withDescriptions(...)` 등)에 넘긴다. 조회 DAO(`..query..`)는 domain-free라 domain enum을 볼 수 없다(`queryShouldNotDependOnDomain`). 참고 구현: `backend/ceo-application/src/main/java/com/tastyhouse/application/shop/service/ShopChangeHistoryListQueryService.java` → `ShopChangeHistoryResult#withDescriptions` |
| enum 카탈로그 응답(`values()` 순회) | `CodeLabelResult(String code, String label)` 목록(`com.tastyhouse.application.shared.port.out`) |
| application이 다시 enum이 필요할 때 | `DayType.valueOf(...)`처럼 **서비스가 승격**한다 |
| ArchUnit | `apiModuleShouldBeDomainModelFree`가 carve-out 없이 `com.tastyhouse.domain..` 전면 금지 |
| 읽기 계약 입력(`*SearchCondition`·`{Ctx}QueryPort` 파라미터)의 enum | **`String`**. QueryService가 조건을 만들 때 `XxxType.from(s).name()`으로 검증·강등하고, ID는 `XxxId.of(id).value()`로 검증 후 `Long`을 넘긴다. 읽기 계약은 domain-free(`readContractsShouldBeFrameworkFree`)이고, `port.out.write`(도메인 타입 `XxxLoadPort`·`XxxSavePort`)만 그 대상에서 빠져 `writePortsShouldOnlyDependOnDomainAndPortOut`(`java..`·`com.tastyhouse.domain..`·`application..port.out..`와 필수 조회의 404 번역용 `ResourceNotFoundException`·`ApplicationErrorCode` 2개 클래스만 허용)이 따로 지킨다 |
| DAO가 enum 상수와 비교할 때 | `.eq(status)` — **비교값을 포트 인자로 받는다.** application(QueryService 등 포트 호출부)이 도메인 enum의 `name()`으로 넘기고(예: `MemberQueryPort#existsByPhoneNumberAndStatusNot(phoneNumber, MemberStatus.DELETED.name())`), 쿼리 모양이 바뀌는 분기는 스펙 record(`ReviewSortSpec`·`ShopReviewTabFilter`·`ProductExposureWindow`), 요청과 무관한 고정값은 정책 record(`ShopDeliveryTipRangePolicy`)로 넘긴다. 조회 DAO에 enum 리터럴·복제 상수를 두지 않는다(쓰기 어댑터 `XxxPersistenceAdapter`만 도메인 enum을 인자로 받아 `name()`으로 푼다). 상수 둘 이상의 집합은 쓰기 어댑터도 직접 나열하지 않고 enum 메서드로 받는다 — [도메인 상태 집합 소유 규칙](#도메인-상태-집합-소유-규칙-상수-둘-이상의-의미-묶음은-도메인-enum이-소유한다). `port.out`에 도메인 enum 복제 문자열 상수(`XxxCodes` 같은)를 두지 않는다 — 도메인 enum과 두 벌이 되고 미사용 상수 경고를 `@SuppressWarnings`로 억제해야 하며(아래 [`@SuppressWarnings` 지양 규칙](code-style.md#suppresswarnings-지양-규칙)), 판매 완료·탈퇴 제외 같은 도메인 정책을 persistence에 박게 된다. `EnumCodeConstantsTest#portOutShouldNotMirrorDomainEnums`가 이를 막는다(허용 `PgProviderCode`). 상세 `application-core/AGENTS.md` "enum 비교값 전달 규칙" |

**함정 — Object 타입 API는 enum→String 전환을 조용히 삼킵니다**: `Map<OrderMethod, ...>.get(dto.orderMethod())`는 `Map.get(Object)`라 필드가 `String`이어도 컴파일되지만 항상 `null`을 돌려줍니다(web `ShopOrderMethodQueryService`의 주문 방식 조회에서 실제 발견). `Map.get`/`containsKey`·`equals`·`Collection.contains`·AssertJ `isEqualTo`가 전부 같은 부류이므로, Result의 문자열을 도메인 enum과 비교·조회할 때는 **먼저 `valueOf`로 승격**합니다. 상세는 `application-core/AGENTS.md`.

| 계층 | enum 타입 | 비고 |
|---|---|---|
| HTTP 경계 (컨트롤러 `@RequestParam`/요청 필드) | `String` / `List<String>` | 도메인 enum을 api 모듈 밖(HTTP)으로 노출하지 않습니다 |
| application 서비스 | 입력은 `String`, 여기서 도메인 enum으로 승격 | `Enum.from(String)` 정적 팩토리로 승격(`valueOf` 산재·`new` 금지) |
| domain 도메인 서비스 public 시그니처 | 도메인 enum | String이 domain로 내려가지 않습니다 |
| 도메인 모델 내부 / 도메인 이벤트 | 도메인 enum | |
| **아웃바운드 — 읽기 계약 `*Result`** (DAO 투영·QueryService) | `String` + 필요 시 `{field}Description`/`{field}DisplayName` | 강등은 여기서 끝나고 api 모듈 `..response..`는 문자열만 받는다 |

- **변환 팩토리 위치**: 도메인 enum 자신에 `static Xxx from(String code)`를 두고, 실패 시 `DomainException(DomainErrorCode.XXX_TYPE_UNKNOWN)`(400)으로 변환합니다(도메인 enum이 던지므로 domain 카탈로그 소속). 생짜 `IllegalArgumentException`(`No enum constant …`)을 노출하지 않습니다. 이는 DTO 조립 규칙("변환 책임을 대상 타입에 위임")과 일관됩니다.

```java
public enum BannerType {

    HOME, SIDEBAR;

    public static BannerType from(String code) {
        try {
            return valueOf(code);
        } catch (IllegalArgumentException e) {
            throw new DomainException(DomainErrorCode.BANNER_TYPE_UNKNOWN,
                DomainErrorCode.BANNER_TYPE_UNKNOWN.getDefaultMessage() + ": " + code);
        }
    }
}
```

- **null 허용 파라미터**(`required = false`)는 Service에서 `s == null ? null : Xxx.from(s)`로 승격해 기존 동작을 보존합니다.
- **Swagger**: String 파라미터는 자동 enum 스키마가 생성되지 않으므로 후보값을 수동 명시합니다 — Request 필드는 `@Schema(allowableValues = {...})`, `@RequestParam`은 `@Parameter(schema = @Schema(allowableValues = {...}))`. 필수 enum 필드의 `@NotNull`은 String 전환 시 `@NotBlank`로 바꿉니다.

reference 구현: `banner` 도메인 — `BannerType.from(String)`, admin 배너 서비스(`String` 수신 후 승격 담당), `BannerApiController`/`BannerCreateRequest`/`BannerUpdateRequest`(`String type` + `allowableValues`). 변환 실패 `DomainException` 선례: `rank` 도메인의 `DomainErrorCode.RANK_TYPE_UNKNOWN`.

## 도메인 상태 집합 소유 규칙 (상수 둘 이상의 의미 묶음은 도메인 enum이 소유한다)

**도메인 enum 상수 둘 이상을 묶어 이름 붙일 수 있는 의미("진행 중"·"종결"·"미결" 등)를 만드는 코드는 그 enum 안에만 둡니다.** 상수 하나와의 비교(`status == PENDING`)는 대상이 아닙니다.

왜: 집합이 enum 밖(어댑터·서비스·테스트 Fake)에 있으면, enum에 상수를 추가할 때 상태 전이 규칙은 같은 파일이라 함께 고치지만 밖의 목록은 아무도 열어 보지 않습니다. 목록 리터럴은 상수가 늘어도 컴파일 에러를 내지 않으므로, 예컨대 `OrderStatus`에 배달 중 상태가 추가되면 탈퇴 차단 판정(`existsInProgressByMemberId`)이 그 상태를 모른 채 탈퇴를 통과시킵니다.

| 위치 | 할 일 | 하지 않을 일 |
|---|---|---|
| 도메인 enum | 집합을 한 번만 정의합니다. 쿼리용 `static Set<X> xxxStatuses()`와 판정용 `boolean isXxx()`를 그 하나에서 파생합니다(`isXxx()` = `xxxStatuses().contains(this)`) | 같은 집합을 `\|\|` 체인과 `Set.of`로 두 벌 정의 |
| 도메인 모델(애그리거트) | enum 메서드 호출 | 이미 이름 붙은 집합을 상수로 다시 나열 |
| application 서비스 | enum 메서드 호출. 읽기 포트에 넘길 때만 `name()` 목록으로 바꿉니다 | `private static final List<X> OPEN_STATUSES = List.of(...)` |
| 쓰기 어댑터 | `X.xxxStatuses().stream().map(X::name).toList()`로 받아 `in(...)`에 넣습니다. 엔티티 컬럼이 `String`이므로 `name()` 변환만 어댑터 몫입니다 | 상수를 직접 나열 |
| 조회 DAO | 포트 인자(`Collection<String>`)로 받습니다([도메인 enum 경계 규칙](#도메인-enum-경계-규칙)) | enum 참조 |

**허용하는 것**

- 모든 상수를 다루는 exhaustive `switch`. 상수가 추가되면 컴파일 에러가 나므로 낡지 않습니다. 다만 결과가 이름 붙일 수 있는 의미라면 enum 메서드로 옮기는 것을 우선합니다(예: `ReleaseTarget#releasesSoldOut`).
- `application..port.out`의 외부 연동용 enum(`PgConfirmFailure`·`PgCancelFailure` 등). 도메인 enum이 아니므로 대상이 아닙니다.
- 에러 카탈로그 `DomainErrorCode`(`domain.exception`). 상태가 아니라 에러코드 목록입니다.

**domain 모듈 안의 판정 기준** (가드 테스트는 domain 밖만 검사하므로 아래는 문서 규칙으로 지킵니다)

- enum에 **이미 이름 붙은 집합 메서드가 있으면** domain 안에서도 그 메서드를 씁니다(예: `Payment#complete` → `PaymentStatus#isAwaitingPgApproval`, `ShopDeliveryAreaAdjustmentRequest#reject` → `DeliveryAreaAdjustmentStatus#isOpen`).
- 이름 붙은 집합이 없는 다음 코드는 대상이 아닙니다. 해당 상태 전이를 소유한 애그리거트·계산기 안에만 있어 밖으로 새지 않기 때문입니다.
  - 애그리거트 상태 전이 전제조건: `BugReport#startProgress`·`resolve`·`reject`·`hold`, `Member#isLoginAllowed`
  - 계산기 내부 분기: `ScheduledOrderPolicy`, `ShopDeliveryTipCalculator`
- 같은 집합이 두 번째 위치에서 필요해지면 그때 enum 메서드로 올립니다.
- 반환 타입은 `Set<X>`를 권장합니다. 강제는 아니며, 선례 `PaymentMethod#onSiteMethods()`의 `List`는 그대로 둡니다. 포트 시그니처가 `List<X>`면 호출부가 `List.copyOf(X.openStatuses())`로 넘깁니다.
- **명명**: 집합 메서드는 복수형 의미 이름(`inProgressStatuses`·`terminatedStatuses`·`openStatuses`), 판정 메서드는 `is` + 같은 의미(`isInProgress`·`isTerminated`·`isOpen`)로 짝을 맞춥니다.
- **의미 설명**: java 파일에는 주석을 쓰지 않습니다. "왜 이 상수들이 진행 중인가"는 `docs/domain/{도메인}.md`에 적습니다.

reference 구현: `backend/domain/src/main/java/com/tastyhouse/domain/reservation/model/ReservationStatus.java` → `blockingStatuses`·`isBlocking`, `backend/domain/src/main/java/com/tastyhouse/domain/payment/model/PaymentMethod.java` → `onSiteMethods`·`isOnSite`, `backend/domain/src/main/java/com/tastyhouse/domain/order/model/OrderStatus.java` → `inProgressStatuses`·`isInProgress`(쓰기 어댑터 `OrderPersistenceAdapter#existsInProgressByMemberId`가 소비).

**가드**: `backend/domain/src/test/java/com/tastyhouse/domain/architecture/DomainEnumSetOwnershipConventionTest.java` → `domainEnumSetsAreOwnedByEnums`. domain 밖 `src/main`·`src/testFixtures` 소스에서 ① `List.of`·`Set.of`·`EnumSet.of`·`Arrays.asList` 인자 안의 같은 도메인 enum 상수 2개 이상, ② 한 식 안에서 같은 도메인 enum 상수와의 `==`/`!=` 비교 2개 이상이 `||`/`&&`로 묶인 것을 실패시킵니다. 문자열 검사라 변수를 거친 비교(`var a = X.A; ... s == a`)와 QueryDSL varargs `in(X.A.name(), X.B.name())`는 잡지 못하므로 위 규칙으로 덮습니다. 가드 상세는 `backend/domain/AGENTS.md`의 봉인·가드 목록, 경위는 [결정 0114](../../AGENTS.md#decision-0114).

## 도메인 컨텍스트 경계 규칙 (ArchUnit 강제 — 봉인 목록 방식)

**domain의 한 바운디드 컨텍스트(`com.tastyhouse.domain.<ctx>`)는 다른 컨텍스트를 ID VO·도메인 이벤트·출력 포트로만 참조하고, 타 컨텍스트의 `model`/`repository`/`service`를 직접 import하지 않는다.** domain에는 25개 컨텍스트가 한 모듈에 공존하는데 컨텍스트 간 의존을 막는 규칙이 하나도 없었고(`DomainPurityTest`는 프레임워크 순수성과 모듈 방향만 검사한다), 그 결과 한 애그리거트의 내부 구현이 다른 컨텍스트에 그대로 노출돼 있었다. 모듈을 컨텍스트별로 쪼개는 대신 ArchUnit으로 경계를 강제한다.

| 대상 | 타 컨텍스트에서 | 이유 |
|---|---|---|
| `<ctx>.vo..` | **허용** | ID VO 참조 — 애그리거트 간 FK 표현의 정상 형태([ID VO 경계 규칙](#id-vo식별자-값-객체-경계-규칙)) |
| `<ctx>.event..` | **허용** | 도메인 이벤트 타입 참조(구독 자체는 application 리스너 몫) |
| `<ctx>.model..` / `.repository..` / `.service..` | **금지** | 애그리거트 내부 구현 |
| `shared..` · `exception..` | **전면 허용** | 컨텍스트가 아니라 전 컨텍스트 공용 |

**신규 컨텍스트 `domain/menureview/`(메뉴 평가)** — 매장 리뷰(`domain/review/`)와 **독립된 축**이라 review 안이 아니라 별도 컨텍스트로 뒀다. 애그리거트 경계(FK 없음·생애주기 무관)와 변경 이유("매장 리뷰와 그 소셜 기능" vs "상품 평점의 근거")가 모두 갈리며, 무엇보다 **경계 규칙이 이 설계의 최상위 불변식을 지켜준다** — 같은 컨텍스트에 두면 나중에 누군가 `review_id`를 붙일 때 아무 규칙도 막지 못하지만, 나눠 두면 그 참조가 즉시 `ContextBoundaryTest` 위반으로 드러난다("어느 쪽을 먼저 하든, 하나만 하든 성립한다"를 빌드가 강제). 타 컨텍스트를 ID VO(`MemberId`·`ShopId`·`ProductId`·`OrderId`·`OrderProductId`)와 이벤트로만 참조하므로 **`SEALED_VIOLATIONS`에 항목이 늘지 않는다**. 도메인 문서는 `docs/domain/menu-review.md`.

- **기존 위반은 고치지 않고 봉인한다**: domain `ContextBoundaryTest.SEALED_VIOLATIONS`에는 1개(`DeliveryAreaProjection`)가 남아 있고, domain에는 컨텍스트 간 순환이 없어 `contextsShouldBeFreeOfCycles`가 봉인 없이 강제한다. 목표는 전면 재설계가 아니라 **현상 동결 + 신규 위반 차단**이며, 방식은 `ErrorCatalogConventionTest`의 봉인 목록과 같은 수동 `Set`이다.
- **서비스 간 경계는 `application-core`의 `ServiceContextBoundaryTest`가 강제한다.** 포트를 주입받는 도메인 서비스는 domain이 아니라 application에 있으므로, 그 서비스들(구조 조건에서 `EXCLUDED_COLLABORATORS`를 뺀 집합 — [앱 모듈 경계 규칙](modules.md#앱-모듈-경계-규칙-앱-마커-제거--앱-소속은-gradle-모듈이-표현한다)의 가드 항목) 사이의 경계를 같은 구조로 강제한다 — 금지는 타 컨텍스트의 domain `model`·`service`와 application `port.out.write`·`service`, 허용은 `vo`·`event`·`port.out`(write 제외). 봉인 목록 `SEALED_VIOLATIONS`와 순환 봉인 `SEALED_CYCLES`(성분 1개)를 가지며, 두 목록 모두 줄어들기만 한다. 아래 SCC 봉인·짝 테스트 항목은 이 테스트에 적용된다.
- **⚠️ 순환은 쌍이 아니라 강결합 성분(SCC) 단위로 봉인한다**: `SliceRule#beFreeOfCycles`는 2노드 상호 참조뿐 아니라 `order → product → shop → order` 같은 **전이 순환**까지 잡으므로, 봉인 목록과 그 짝 테스트도 같은 단위여야 한다. 쌍으로 적으면 두 모델이 어긋나 **짝 테스트가 "이 쌍을 지우라"고 지시했는데 그대로 따르면 정작 전이 순환이 드러나 규칙이 깨지는** 모순이 생긴다. 실제로 이 저장소의 순환은 `order↔shop`·`review↔shop` 두 쌍이 아니라 **`product`까지 포함한 4-노드 성분 하나**이며, 쌍 표기로는 `product`가 봉인 목록에 이름조차 등장하지 않아 감사(audit)가 불가능했다(리뷰에서 발견해 SCC 단위로 교정).
- **⚠️ 봉인 목록에 새 항목을 추가하지 말 것.** 목록은 **줄어들기만 해야 한다** — 항목 추가는 새 위반을 승인하는 것이다. 신규 코드는 규칙을 지키고, 기존 위반을 해소했으면 그 클래스를 목록에서 지운다.
- **짝 테스트가 봉인의 낡음을 잡는다**: `sealedViolationsShouldNotBeStale()`·`sealedCyclesShouldNotBeStale()`이 "목록에 있는데 실제로는 더 이상 위반하지 않는"(순환은 "성분이 사라졌거나 더 작아진") 항목을 찾아 실패시킨다(수동 목록을 택할 때의 필수 조건). 봉인이 전부 해소되면 `sealedViolationListShouldNotBeEmpty()`가 실패해 **봉인 장치 자체를 제거하고 순수 강제로 전환하라**고 알려준다.
- **순환 제외는 성분 "안쪽"으로만 한다**: `SliceRule#ignoreDependency(from, to)`의 양쪽에 **같은 성분**을 걸어, 출발·도착이 모두 그 성분에 속할 때만 무시한다. "봉인 컨텍스트가 관여하는 의존을 통째로 무시"하면 예컨대 `order→member` 같은 성분 밖 신규 순환까지 함께 가려진다.
- **하위 패키지 판정은 클래스명을 빼고 패키지 세그먼트만 스캔한다**: 마지막 세그먼트(클래스명)까지 훑으면 컨텍스트 루트에 놓인 클래스명이 우연히 세그먼트 목록과 겹칠 때(`<ctx>.Event`·`<ctx>.Model` 등) 하위 패키지로 오인된다. **`event`는 실제 컨텍스트명이자 허용 세그먼트**라 이 충돌이 한 걸음 거리에 있다.
- **판정 근거는 import가 아니라 ArchUnit 의존 그래프다**: 필드·시그니처·제네릭 파라미터 같은 간접 참조까지 잡힌다. 봉인 목록은 파일 단위(최상위 클래스)로 관리하므로 중첩·익명 클래스(`Xxx$1`)를 별도 등재하지 않는다.
- **`member.follow`·`member.referral`처럼 컨텍스트 아래 한 겹이 더 있어도 동작한다**: 하위 패키지 판정이 "허용/금지 목록에 있는 세그먼트를 앞에서부터 찾는" 방식이라 중첩 깊이에 무관하다.
- **`allowEmptyShould(true)`를 쓰지 않는다**(공허 통과 금지 — `DomainPurityTest`·`LayerRulesTest` 개정 선례).

### 크로스 컨텍스트 결합 해소 패턴 (step 7에서 확립)

경계 위반을 실제로 걷어낼 때 쓰는 세 가지 형태다. 어느 것을 쓸지는 **그 규칙을 누가 소유해야 하는가**로 정한다.

- **검증·조회를 소유 컨텍스트의 서비스로 밀어낸다 (기본형)**: 소비 컨텍스트가 타 컨텍스트의 모델·리포지토리를 직접 주입해 검증하고 있으면, 그 검증을 **소유 컨텍스트의 도메인 서비스**로 옮기고 소비 측은 결과 record만 받는다. 소유 컨텍스트가 정책을 바꿔도 소비 경로가 낡은 규칙으로 남지 않는다. reference: `OrderProductValidationService`(product 소유 — 상품 존재·판매중지·옵션 검증 + `OrderProductSnapshot`), `ShopOrderContextService`(shop 소유 — 가게 로드·주문가능·최소주문금액·배달지역·배달팁·예약슬롯 파사드), `OrdererLookupService`(member 소유 — `OrdererSnapshot`).
  - **애그리거트를 밖으로 내보내지 않는다**: 여러 단계가 같은 애그리거트를 재사용해야 하면, 값 접근자가 package-private인 **핸들**(`ShopOrderContextService.OrderableShop`)로 감싸 돌려준다. 소비 측은 그 핸들을 이후 단계에 되돌려주는 토큰으로만 쓰므로, 애그리거트를 한 번만 읽으면서도 타 컨텍스트가 모델을 import하지 않는다.
  - **입력도 소유 컨텍스트의 타입으로 받는다**: 소비 컨텍스트의 요청 record를 그대로 넘기면 방향만 뒤집힌 위반이 된다(`OrderPlacementItem` → product). 검증에 필요한 값만 담은 소유 컨텍스트 입력 record를 두고 호출부가 변환한다(`OrderLineSelection`).
  - **⚠️ 파사드가 또 다른 컨텍스트를 끌어들이지 않는지 확인한다**: 이관 대상 코드가 제3 컨텍스트를 쓰고 있으면 파사드가 그 위반을 물려받는다. 이미 해석된 값으로 받아 판정을 호출부에 남긴다 — `ShopOrderContextService`는 `holiday`의 `PublicHolidayCalendar`를 주입받지 않고 `boolean publicHoliday`를 받는다(순수 계산기가 해석된 값을 받는 것과 같은 형태).
- **VO 팩토리는 타 컨텍스트 타입 대신 원시값을 받는다**: `@Embedded` 스냅샷 VO가 다른 컨텍스트의 애그리거트·모델을 팩토리 파라미터로 받으면 그 VO 파일 자체가 경계를 위반한다. 값을 낱개로 받고, 꺼내 넘기는 책임은 VO를 만드는 서비스가 진다. reference: `OrderDeliveryDestination.of(...)`(과거 `MemberDeliveryAddress` 수신 → 7개 원시값), `OrderSchedule.of(...)`(과거 `ScheduledOrderSlot` 수신 → 시작·종료 시각 2개). **같은 타입 파라미터가 연속하므로 자리를 바꿔도 컴파일되고 값만 조용히 뒤바뀐다** — 호출부에서 한 인자씩 대조한다([DTO 조립 규칙](code-style.md#dto-조립-규칙-new-직접-호출-지양)의 동일 경고).
  - 서비스 반환 타입도 같다 — `ScheduledOrderSlotService#resolveSlot`은 order의 `OrderSchedule`이 아니라 shop 소유 `ScheduledOrderSlot`을 돌려준다.
- **양쪽 컨텍스트의 어휘인 enum은 `shared`로 옮긴다**: 어느 한쪽의 애그리거트 내부 구현이 아니라 두 컨텍스트가 대등하게 쓰는 개념이면 `shared`가 소유한다(경계 규칙이 `shared`를 전면 허용하므로 양방향이 정상 참조가 된다). reference: `OrderMethod`(과거 `shop.model` → `shared.model`. `Order`·`OrderSchedule`이 필드로 보유해 order → shop 위반이었는데, **`order.model`로 옮기면 방향만 뒤집혀 shop 쪽 18개 클래스가 새로 위반**하므로 `shared`가 유일한 해답이었다. `ApprovalStatus` 선례).
  - **상수명을 바꾸지 않으면 DB·API 계약은 무변경이다**: `EnumType.STRING` + `VARCHAR` 저장이라 저장값과 HTTP 문자열이 상수명에 묶여 있다. 패키지 이동은 순수 컴파일타임 재배치이므로 마이그레이션이 필요 없다.
  - **⚠️ 이동 방향을 정하기 전에 양쪽 참조 수를 센다**: 위반을 없애려다 더 많은 위반을 만드는 것이 이 작업의 주된 실패 형태다. 봉인 목록은 줄어들기만 해야 하므로, 이동 후 위반이 늘면 그 방향은 오답이다.

### 인바운드 포트(UseCase 인터페이스)를 도입한다 — 완전 매핑 전략

**인바운드 포트를 두지 말자는 논거는 그럴듯해서 같은 논의가 다시 열리기 쉽다. 그래서 도입 근거를 여기 고정한다**([결정 0005](../../AGENTS.md#decision-0005)).

- **반대 논거는 사실이다**: UseCase 인터페이스는 구현체가 하나뿐이고 소비자도 모듈당 하나뿐이라 **다형성·교체 가능성의 실익은 0에 가깝다.** 이 점을 부정해서 도입하는 것이 아니다.
- **도입 근거는 다형성이 아니라 다음 두 가지다**:
  1. **컴파일 게이트** — 컨트롤러가 `application/service/`의 구체 클래스를 아예 모르게 만든다. ArchUnit은 위반을 *사후에* 잡지만, 컨트롤러가 UseCase 타입만 주입받으면 구체 서비스에 손대는 코드가 **애초에 컴파일되지 않는다**. 경계 강제 수단의 등급이 한 단계 올라간다.
  2. **경계 계약의 문서화** — UseCase 인터페이스 한 파일이 그 애그리거트의 연산 계약(어떤 명령이 있고 무엇을 받아 무엇을 돌려주는가)을 한눈에 고정한다. 구현 본문에 섞여 있던 계약이 별도 파일로 드러난다.
- **입도 규칙 — 연산 하나당 포트 하나**: web·admin·ceo 전부 연산 하나당 UseCase 하나, 서비스 하나다(아래 [CQRS 분리 규칙](ports-cqrs.md#application-서비스-cqrs-분리-규칙-도메인commandservice도메인queryservice)). application `LayerRulesTest#useCasesShouldDeclareSingleOperation`이 포트당 추상 메서드 1개를, `#useCaseServicesShouldImplementExactlyOneUseCase`가 서비스당 포트 1개를 강제한다(batch 출처는 제외 — `*SchedulerService` 9개가 이미 1:1이다)([결정 0043](../../application-core/AGENTS.md#decision-0043)).
- **컨텍스트별 모듈 분할은 여전히 하지 않는다**: 경계는 ArchUnit + 위 컴파일 게이트로 충분하며, 25개 모듈로 쪼개면 빌드 그래프·`settings.gradle`·의존 선언이 그만큼 늘어난다. 모듈 분할이 주는 강한 보장이 필요한 것은 **모듈 간 방향 의존**(domain ← infrastructure ← api)이고 그쪽은 이미 분리돼 있다.
  - **이 항목은 "컨텍스트별" 분할 금지이지 "계층별" 분할 금지가 아니다.** 모듈 경계는 "계층 × 앱" 2차원이다:
    - **계층 위반**(서비스가 컨트롤러를 참조, application이 infra를 참조)은 ArchUnit 사후 검출이 아니라 **컴파일 에러**다 — 위 컴파일 게이트 논거를 모듈 수준으로 한 단계 더 밀어붙인 것이다.
    - **앱 축**은 `{web,admin,ceo,batch}-application` 4모듈이 표현한다(위 [앱 모듈 경계 규칙](modules.md#앱-모듈-경계-규칙-앱-마커-제거--앱-소속은-gradle-모듈이-표현한다)).
    - **컨텍스트 경계는 모듈이 아니다.** 25개 컨텍스트의 수평 경계는 `domain`의 ArchUnit `ContextBoundaryTest`(봉인 목록)와 application의 `ServiceContextBoundaryTest`가 담당한다. 분할 대상이 "컨텍스트"(25개, 수평)가 아니라 "계층 × 앱"(수직)이라 모듈 폭증이 일어나지 않는다.
  - **읽기 계약 전용 모듈은 없다** — 계약은 전부 `application-core`가 소유한다. 위 [소유 규칙](ports-cqrs.md#query-daoqueryportresult-dtosearchcondition-소유-규칙-읽기-계약은-전부-application-core가-소유-구현은-infrastructurejpa) 참고.

reference 구현: `domain/src/test/.../architecture/ContextBoundaryTest`(경계 규칙 1 + 순환 규칙 1 + 봉인 짝 테스트 3). 같은 모듈의 `DomainPurityTest`(프레임워크 순수성·모듈 방향)와 역할이 겹치지 않는다 — 이쪽은 **컨텍스트 간 수평 경계**만 본다.

## 인증코드 발송은 발급과 원자적으로 수행하는 규칙 (도메인 서비스에 Sender 포트 주입)

**인증코드 발급 서비스는 출력 포트(`MailSenderPort`/`SmsSenderPort`)를 주입받아 `issue()` 안에서 저장과 발송을 함께 수행합니다.** 발송 호출을 api 계층 command 서비스나 이벤트 리스너로 미루지 않습니다.

두 서비스 `MailVerificationService`·`SmsVerificationService`와 포트 `MailSenderPort`·`SmsSenderPort`는 `web-application`의 `emailverification`·`phoneverification` 패키지에 있고(`@Service`, 발송 포트 구현이 web에만 있으므로), 벤더는 발송 실패를 예외로 던지지 않고 `MailSendResult(success, cause)`/`SmsSendResult(failure, cause)`(enum `SmsSendFailure{NO_RESPONSE,FAILED,API_ERROR}`) 결과 record를 돌려준다. 두 서비스가 실패 결과를 `ApplicationException(WebErrorCode.MAIL_SEND_FAILED, cause)`/`WebErrorCode.SMS_SEND_{NO_RESPONSE,FAILED,API_ERROR}`로 번역한다. 두 서비스에는 `@Transactional`이 없고 트랜잭션 경계는 호출하는 유스케이스 서비스가 가지므로, 실패 시 예외 전파로 같은 트랜잭션이 롤백된다([결정 0026](../../application-core/AGENTS.md#decision-0026)).

- **이 규칙이 생긴 이유(실제 장애)**: 발송 책임이 호출부에 흩어져 있으면 누락이 생긴다 — 실제로 `AuthPasswordResetService`(비밀번호 재설정 파사드)만 `issue()` 후 `mailSender.send()`를 직접 호출했고, **인증코드 발송 API 경로 두 개는 그 호출을 빠뜨려 코드를 DB에 저장만 하고 발송하지 않았습니다**(사용자는 200을 받지만 메일/SMS를 받지 못함). 발급의 정의에 발송을 포함시키면 이 누락이 구조적으로 불가능해집니다.
- **롤백 의미가 이 도메인에서는 올바릅니다**: 발송이 실패하면 예외가 전파되어 인증 레코드 저장도 롤백됩니다. 인증코드는 발송되지 않으면 존재 가치가 0이므로, DB에 PENDING 코드만 남는 유령 레코드보다 502를 반환하는 것이 옳습니다. (일반적으로 "외부 I/O를 트랜잭션에 넣지 말라"가 정석이지만 그 규칙은 외부 호출 실패 시 로컬 커밋을 살려야 할 때 적용됩니다 — 여기는 반대입니다.)
- **발송 문구는 발급 서비스가 소유합니다**: `{도메인}VerificationMessage`(package-private)를 발급 서비스와 같은 패키지에 두고, 목적별 분기가 필요하면 `{도메인}VerificationPurpose` enum으로 나눕니다. 문구에 노출되는 유효시간이 애그리거트의 만료 정책과 같은 값이어야 하고, 소비 모듈이 늘어날 때 문구가 복제되어 갈라지는 것을 막습니다. Spring `MessageSource`는 쓰지 않으며, i18n이 필요해지면 포트로 승격합니다.
- **이벤트 리스너에 발송을 두지 않습니다**: 도메인 이벤트(`MailVerifiedEvent`/`SmsVerifiedEvent`)는 인증 **완료** 시점이고 발송은 **발급** 시점에 필요해 시점이 다릅니다. 리스너는 크로스커팅 관찰(로깅·향후 퍼널 집계) 역할만 맡고 도메인별로 분리해 둡니다.
- **일반화**: 출력 포트 호출(발송·업로드 등)이 불변식의 구성요소이면 도메인 서비스가 그 호출을 소유합니다 — SRP는 "메서드가 한 동작만"이 아니라 "클래스가 변경될 이유가 하나"이며, 여기서 변경 이유는 "인증코드 발급·검증 정책" 하나입니다. 의존 방향도 안쪽을 향합니다(포트는 application 선언, 구현은 외부 연동 모듈 — 메일·SMS는 벤더 모듈 `infrastructure:{javamail,solapi}`, AWS 대안은 `aws-ses`·`aws-sns`).
- **유효시간 상수는 도메인 모델이 단독 소유합니다**: 발송 문구에 노출되는 유효시간을 문구 유틸에 리터럴로 복제하지 않고 `{애그리거트}.EXPIRATION_MINUTES`를 참조합니다 — 복제하면 한쪽만 바뀌어 "실제 만료 10분 / 안내 문구 5분" 같은 불일치가 테스트에도 걸리지 않고 생깁니다.
- **회귀 방어 테스트가 필수입니다**: `{도메인}VerificationServiceTest`에 fake Sender를 주입해 "`issue`가 발급한 코드를 담아 발송한다"를 검증합니다. 이 테스트가 있으면 위 누락이 CI에서 잡힙니다(발송 호출을 제거하면 실제로 실패하는 것까지 확인).

reference 구현: `web-application`의 `emailverification/service/MailVerificationService#issue`(`MailSenderPort` 주입 + `MailVerificationMessage`로 목적별 문구)·`phoneverification/service/SmsVerificationService#issue`(둘 다 `@Service` — 발송 포트 구현이 web에만 있어 web 전용 모듈에 있다), 테스트는 `web-application`의 `MailVerificationServiceTest`·`SmsVerificationServiceTest`. `AuthPasswordResetService`는 `MailSenderPort`를 직접 의존하지 않고 `mailVerificationService.issue(username, PASSWORD_RESET)` 한 줄로 발급·발송한다.

## 크로스 컨텍스트 후처리를 AFTER_COMMIT 리스너로 이관할 때의 규칙

**위 "인증코드는 발급과 발송을 원자적으로"와 반대 방향의 선택을 하는 경우가 있습니다.** 두 규칙이 모순이 아니라는 것과, 어느 쪽을 택할지의 판단 기준을 남깁니다.

| 판단 질문 | 예 → 동기(같은 트랜잭션) | 아니오 → AFTER_COMMIT 리스너 |
|---|---|---|
| **후처리가 실패하면 원본도 없던 일이 되어야 하는가?** | 인증코드 발급 — 발송 안 된 코드는 존재 가치가 0 | 추천 등록 — 보상이 늦어도 추천 관계 자체는 유효 |
| 원본과 후처리가 같은 컨텍스트의 불변식인가? | 발급·발송이 곧 "인증코드 정책" 하나 | 추천 관계는 member, 적립은 point |

- **이관의 이득은 컨텍스트 결합 제거입니다**: `ReferralRegistrationService`가 point의 애그리거트·리포지토리를 직접 주입해 적립 불변식(잔액 증가 + EARNED 이력 + 적립 이벤트)을 재구현하던 것을, `PointLedgerService` 단일 원천으로 되돌렸습니다. 그 결과 `member,point` 컨텍스트 순환도 함께 사라졌습니다.
- **⚠️ 트레이드오프를 반드시 상태로 식별 가능하게 만듭니다**: AFTER_COMMIT 리스너가 실패하면 원본은 커밋됐는데 후처리만 유실됩니다. **원본의 "완료" 상태 전이를 후처리와 같은 리스너 안에, 후처리 뒤에 두십시오** — 그러면 실패 건이 `PENDING`에 남아 재처리 대상으로 식별됩니다. 전이를 원본 트랜잭션에 남겨 두면 "완료로 표시됐지만 후처리는 안 된" 건이 되어 사후 추적이 불가능해집니다(`ReferralRegistrationService`는 `reward()` 전이를 리스너로 함께 옮겼습니다).
- **상태 전이 자체는 소유 컨텍스트의 도메인 서비스가 갖습니다**: 리스너가 write 포트를 직접 주입해 `findById → 전이 → save`를 조립하면 그 절차가 리스너에 흩어져, 다른 경로(관리자 수동 보정 등)가 생길 때 규칙이 갈립니다. reference: `ReferralRewardCompletionService`(`lockPending` — 행 잠금 후 `PENDING` 판정, `complete` — 보상 완료 전이).
- **원본 전이를 리스너로 옮길 수 없으면 "정산 행"으로 표시합니다.** 외부 부작용이 이미 확정돼 원본 전이가 무조건 커밋돼야 하는 경우(PG 환불이 끝난 결제 취소 등)에는 위 규칙을 그대로 쓸 수 없습니다. 이때는 (1) 원본 트랜잭션이 후처리에 필요한 값을 **스냅샷으로 복사한 정산 행을 `PENDING`으로 insert**하고, (2) 리스너가 후처리를 마친 뒤 **같은 트랜잭션에서 정산 행을 완료 전이**하며(후처리 중 예외면 전체 롤백 → `PENDING` 유지), (3) batch는 `PENDING` 행을 조건부 UPDATE로 선점한 트랜잭션에서 **재처리 이벤트를 발행해 같은 리스너를 다시 태웁니다**(쿠폰·포인트 조립 로직이 리스너 한 벌). 정산 서비스는 자기 컨텍스트(payment)의 상태 전이만 하고, 다른 컨텍스트 호출은 `..listener..` 패키지의 리스너가 조립합니다(`ServiceContextBoundaryTest` 대상 밖). 리스너와 batch가 같은 행을 동시에 처리해도 둘 다 행 잠금 뒤 `PENDING`을 다시 판정해 한쪽만 처리합니다. 재처리 대상 조회의 운영 컬럼(`retry_attempt_count`·`retry_next_at`)은 도메인 모델에 두지 않고 `insertable = false, updatable = false` + QueryDSL 조건부 UPDATE로만 씁니다. 도입 근거는 [결정 0076](../../../docs/domain/payment.md#decision-0076)입니다.
- **리스너는 `@Transactional(propagation = REQUIRES_NEW)`를 함께 답니다**(`PaymentEventListener` 선례) — `AFTER_COMMIT`은 원본 트랜잭션이 끝난 뒤이므로 새 트랜잭션이 없으면 쓰기가 커밋되지 않습니다.
- **회귀 방어 테스트가 필수입니다**: 리스너 단위 테스트로 (1) 후처리가 실제로 수행되는지, (2) **후처리 실패 시 완료 전이가 일어나지 않는지**를 함께 검증합니다. reference: `ReferralRegisteredEventListenerTest`.

reference 구현: `ReferralRegistrationService`(등록 + 이벤트 발행만) → `ReferralRegisteredEventListener`(`lockPending` → 적립 2건 → `complete`) → `PointLedgerService`·`ReferralRewardCompletionService`, 실패 건 재처리는 `backend/batch-application/src/main/java/com/tastyhouse/application/member/referral/service/ReferralRewardRetryExecutor.java`(`requestRetryInNewTx` — 잠금 후 `PENDING`이면 이벤트 재발행). 정산 행 변형의 reference는 `backend/application-core/src/main/java/com/tastyhouse/application/payment/listener/PaymentEventListener.java`(`settleCancellation`·`settleOnSiteEarn` — 후처리 뒤 완료 전이), `backend/application-core/src/main/java/com/tastyhouse/application/payment/service/PaymentBenefitSettlementService.java`(`register`·`lock`·`lockPending`·`complete`·`voidEarn`), `backend/batch-application/src/main/java/com/tastyhouse/application/payment/service/PaymentBenefitSettlementRetryExecutor.java`(`requestRetryInNewTx` — 선점 후 재처리 이벤트 발행), 테스트 `PaymentEventListenerTest`.

## 점주 가게 관리(ceo-api) 소유권 검증 규칙

**ceo-api의 모든 가게 관리 엔드포인트는 도메인 계층 호출 전에 소유권을 검증한다.** 점주(`ceoId`)는 자기 소유 가게(`shop.ceoId == ceoId`)에만 접근할 수 있어야 하므로, `ceo-application`의 `shop/service/ShopOwnershipValidator`(`@Component`)의 `Shop validateOwnership(Long ceoId, Long shopId)`를 컨트롤러→Service 경로에서 먼저 호출하고, 불일치·미배정 시 `ApplicationException(ApplicationErrorCode.SHOP_ACCESS_DENIED)`(403)을 던진다. 이 검증기는 domain이 아니라 **점주 앱의 application 계층(`ceo-application` 모듈의 `shop` 패키지)에 둔다** — admin(무제한)·web(회원 관점)과 구분되는 ceo 고유의 인가 관심사이기 때문이다(모듈 경계 규칙의 "도메인 포트 없는 관심사는 presentation에" 원칙과 일관). `CustomUserDetails`는 `ceoId`만 노출하므로 `shopId`는 경로/바디로 받아 이 검증기로 확인한다.

- **가게 행을 저장하는 경로는 `validateOwnershipForUpdate`, 나머지는 `validateOwnership`을 쓴다.** 가게 행에는 점주 id가 함께 있고 저장은 모든 컬럼을 쓰므로, 잠그지 않고 검사하면 그 사이 관리자가 회수한 권한을 옛 값으로 되돌린다. `validateOwnershipForUpdate`는 가게를 잠근 뒤 최신 점주로 판정한다. 저장을 다른 서비스에 맡기는 경로(노출 상태·공휴일 휴무·전화번호·가격 교체)도 대상이며, 가드가 보지 못하므로 새 경로를 만들 때 직접 확인한다. **가게 행을 저장하지 않아도 가게당 하나만 두는 규칙을 지키는 경로는 `validateOwnershipForUpdate`를 쓴다** — 공지 노출 변경(`ShopNoticeOwnerExposureChangeService`)과 노출하며 등록하는 공지(`ShopNoticeOwnerCreateService`)가 그렇다. 가게 잠금이 같은 가게의 노출 공지 변경을 한 번에 하나씩 처리하게 하고, 두 공지를 동시에 노출할 때 서로의 공지를 기다리는 교착을 막는다. 대표번호 지정·삭제도 가게 잠금으로 "대표는 하나"를 지킨다(가게의 대표번호 컬럼도 저장한다). 가게 잠금이 트랜잭션의 첫 조회여야 하므로, 하위 리소스로 가게를 역조회할 때는 엔티티 대신 가게 id만 읽는다(`ShopPhoneNumberLoadPort#findShopIdById`). 그 밖에 가게를 저장하지 않는 경로까지 잠그면 조회끼리 서로 기다리므로 쓰지 않는다([결정 0117](../../AGENTS.md#decision-0117)).
- **점주-가게 연결**: `Shop`에 `ceoId`(nullable, `@Convert` 없이 raw `Long` FK) 컬럼을 두어 1점주 N가게를 표현한다. 배정은 admin-api의 `ShopCreateCommand.ceoId`로 관리자가 수행하고, `Shop` 도메인은 `assignCeo(Long)`로 배정한다. `ShopSearchCondition.ceoId`로 "내 가게" 목록을 필터링한다.
- **개별 리소스 삭제/변경 시 소유권 검증**: 하위 리소스 식별자만 경로에 있어도(예: `/v1/phone-numbers/{phoneNumberId}`) 대상 행의 LoadPort(`findById`/`findClosedDayById` 등과 `getShopId()`, 또는 가게 id만 읽는 `ShopPhoneNumberLoadPort#findShopIdById`)로 역조회할 수 있으면 반드시 검증한다. 영업시간·휴게시간·휴무일은 `ceo-application`의 `shop/service/ShopBusinessHourOwnerValidator`(`validateBusinessHourOwnership`·`validateBreakTimeOwnership`·`validateClosedDayOwnership`)가, 임시휴무·전화번호·배달지역은 각 ceo 서비스(`ShopTemporaryClosureDeleteService`·`ShopPhoneNumberDeleteService`·`ShopPhoneNumberPrimaryDesignateService`·`ShopDeliveryAreaDeleteService`)가 조회 → `ShopOwnershipValidator` → 위임 순서로 검증한다. 검증은 application-core의 공용 도메인 서비스가 아니라 ceo 서비스에 둔다 — admin도 같은 core 서비스를 쓰고 관리자는 모든 가게를 다루기 때문이다. 근거와 남의 것 403·휴무일 없음 200 규칙은 `application-core/AGENTS.md`의 [소유권 역조회를 생략하지 않는다](../../application-core/AGENTS.md#소유권-역조회를-생략하지-않는다--실제-idor-사고의-근거) 절에 있다.

## 이미지 변경 승인 워크플로 규칙 (공용 `ApprovalStatus`)

**"점주 이미지 변경요청 → 관리자 검수 → 승인 시 반영"이 반복되는 상표·대표이미지는 도메인마다 status를 두지 않고 공용 애그리거트 하나로 통합한다.** `shop/model/ShopImageChangeRequest`(imageType: `ShopImageType`[TRADEMARK/THUMBNAIL], imageFileId, status, rejectReason)가 `core/shared/model/ApprovalStatus`(PENDING/APPROVED/REJECTED)를 상태로 갖고, `approve()`/`reject(reason)` 상태전이(PENDING이 아니면 `SHOP_IMAGE_CHANGE_REQUEST_NOT_PENDING`)를 수행한다. `approveImageChange`는 승인과 동시에 `Shop.changeTrademarkImage`/`changeThumbnailImage`로 반영하고 명시적 save한다. 같은 가게·같은 imageType에 PENDING이 2건 생기지 않도록 `requestImageChange`가 `existsByShopIdAndImageTypeAndStatus(..., PENDING)`으로 중복을 막는다(`SHOP_IMAGE_CHANGE_REQUEST_ALREADY_PENDING`). 가게 노출정지 변경은 PENDING 요청이 있으면 `SHOP_STATUS_CHANGE_BLOCKED_BY_PENDING_REQUEST`로 차단한다.

- **승인 vs 즉시반영 구분**: 검수 대상이 명확한(이미지) 것만 승인 워크플로를 쓴다. 가게소개·찾아오는길은 금칙어 검수 통과 시 **즉시 반영**, 콘텐츠보드는 **즉시 노출 + 관리자 사후 숨김(`hide()`)/삭제**로 처리한다(배민 PDF 원문 동작과 일치).
- **이미지 규격 검증**: 형식/용량/해상도/비율 검증은 presentation(`ceoapi/shop/ShopImageSpecValidator`)에서 `ImageIO`로 업로드 전 수행하고, 통과분만 `FileService`로 업로드한다(도메인 계층은 fileId만 받음). 검증 실패는 `SHOP_IMAGE_SPEC_INVALID`로 통일한다.

## 금칙어 검수 규칙 (read-only `ProhibitedWord` + 공용 Validator)

**가게소개(500자)·찾아오는길(200자) 등 점주 입력 텍스트는 저장 전 공용 금칙어 검증을 통과해야 한다.** `shop/model/ProhibitedWord`는 Java 계층에 생성 경로가 없는 **read-only 애그리거트**(`reconstitute`만 공개, SQL 시드로 `PROHIBITED_WORD` 테이블 관리 — search 도메인 `RecommendedKeyword` 선례)이고, `shop/application/ProhibitedWordValidator`(@Component)의 `List<String> findViolations(String)`·`void validate(String)`(위반 시 `SHOP_TEXT_PROHIBITED_WORD`)를 command 서비스가 저장 직전 호출한다. ceo-api는 사전 검증 엔드포인트(`.../introduction/validate`)로 위반 단어 목록을 미리 반환한다.

reference 구현: `shop` 도메인의 점주 관리 기능 전반 — 소유권 `ShopOwnershipValidator`, 승인 워크플로 `ShopImageChangeRequest`/`ApprovalStatus`, 금칙어 `ProhibitedWordValidator`/`ProhibitedWord`, 그리고 이 규칙을 따르는 ceo-api `shop/` 하위 도메인별 컨트롤러·Service(영업시간·휴무일·전화번호·상태·소개·편의정보·상표·콘텐츠보드·임시중지·위생) 및 admin-api의 검수 API(`ShopImageChangeAdminApiController` 등).

## 요청 인덱스 동기화 규칙 (파생 읽기모델은 원본 전이와 같은 트랜잭션에서 Recorder 경유)

**"관리자 처리를 기다리는" 성격의 애그리거트를 새로 만들면, 그 도메인 서비스의 <b>모든 상태 전이</b>에 `ShopRequestIndexRecorder`를 배선한다.** 요청처리 현황(`SHOP_REQUEST_INDEX`)은 유형별 원본 테이블이 분리돼 있는데도 통합 목록·상세·취소·문의를 단일 식별자로 제공하기 위한 파생 읽기모델이며, 배선이 빠지면 그 유형의 요청이 <b>목록에서 아예 보이지 않거나</b> 상태가 영구히 어긋난다.

- **인덱스는 파생 읽기모델이고 진실원은 원본 애그리거트다.** 상세 조회는 인덱스에서 `requestType`/`sourceRequestId`만 얻어 유형별 원본을 투영하고, `status`·`rejectReason`도 원본 값으로 응답한다. 이렇게 두면 drift가 생겨도 영향 범위가 "목록 배지" 하나로 좁혀진다. 반대로 상세까지 인덱스 값으로 응답하면 drift가 곧 오답이 된다.
- **도메인 이벤트·`@TransactionalEventListener(AFTER_COMMIT)`를 쓰지 않는다.** 기록 유실이 곧 "요청이 목록에서 사라짐"이므로 원본 상태 전이와 같은 트랜잭션에서 동기 기록한다(`ShopChangeHistoryRecorder`가 동기 기록을 택한 것과 같은 이유).
- **배선 지점은 domain 도메인 서비스로만 한정한다.** api 모듈 CommandService에 배선하면 같은 전이가 ceo/admin 두 모듈에 흩어져 한쪽이 반드시 빠진다. 도메인 서비스는 이미 원본 애그리거트를 손에 들고 있어 추가 조회가 0회다. Recorder를 **생성자 필수 의존**으로 받아, 새 전이 메서드를 만들 때 배선 필요성이 컴파일 단계에서 드러나게 한다.
- **`UNIQUE (request_type, source_request_id)`가 멱등성의 구조적 보증이다.** 배선 중복은 즉시 드러나고 조용한 중복행이 생기지 않는다.
- **`syncStatus`가 인덱스 행을 못 찾으면 `SHOP_REQUEST_NOT_FOUND`로 실패시켜 원본 트랜잭션을 롤백한다.** 조용히 무시하면 원본만 전이돼 목록이 영구히 어긋난다(백필 누락이 이 경로로 드러난다).
- **원본 → 통합 상태 매핑은 Recorder의 private static 메서드가 소유한다.** 공용 `ApprovalStatus`에 shop 요청 전용 변환 메서드를 넣지 않는다(공용 enum이 특정 컨텍스트를 알게 되는 역방향 의존). 매핑은 `valueOf`가 아니라 **switch**로 쓴다 — 어느 한쪽에 상수가 추가되면 컴파일이 깨져 누락이 드러난다.
- **전이 메서드 목록에 대해 항목별 테스트를 쓴다.** 전이를 추가하고 배선을 잊는 실수는 리뷰가 아니라 테스트가 잡아야 한다.
- **변경이력과 기록 범위가 다르다.** `ShopChangeHistory`는 점주의 **요청 시점만** 남긴다(검수는 "가게 설정 변경"이 아니다). 인덱스는 **모든 전이**를 남긴다("내가 낸 요청이 어떻게 처리됐는가"에서는 검수 결과가 곧 본문이다). 한쪽 규칙을 다른 쪽에 복사하지 말 것.
- **조회 기간 상한을 두지 않는다.** 변경이력의 6개월 제한(`SHOP_CHANGE_HISTORY_DATE_OUT_OF_RANGE`)을 대칭성을 이유로 복제하지 않는다 — 요청처리 현황은 오래된 건도 반려 사유·재요청 근거로 열람해야 한다. 이 판단의 대상 코드는 `backend/ceo-application/src/main/java/com/tastyhouse/application/shop/service/ShopRequestListQueryService.java` → `getRequests`다(유스케이스 분리 전 이름은 `ShopRequestQueryService`. 과거 Javadoc에 있던 근거는 java 주석 금지로 이 문서가 소유한다).

reference 구현: `application-core`의 `shop/service/ShopRequestIndexRecorder`(매핑 2개 + `syncCanceled` + 가게 일치 재검증), 배선 지점 `ShopImageApprovalService`(요청·승인·반려 3곳)·`ShopDeliveryAreaAdjustmentService`(접수·개시·완료·반려 4곳), 읽기 측 `infrastructure:jpa`의 `shop/query/ShopRequestQueryAdapter`, 봉인 테스트 `ShopRequestIndexRecorderTest`·`ShopImageApprovalServiceTest`·`ShopDeliveryAreaAdjustmentServiceTest`, fake `RecordingShopRequestIndexPersistence`.

## 요청 취소 규칙 (CANCELED는 원본 enum에 두고, 대기중만 취소)

**점주의 요청 취소는 인덱스가 아니라 <b>원본 애그리거트의 상태 전이</b>다.** 인덱스에만 `CANCELED`를 두면 진실원이 실제로 갈라진다 — 원본이 `PENDING`으로 남아 (1) `existsByShopIdAndImageTypeAndStatus(PENDING)` 중복 차단이 **취소 후에도 재요청을 막고**, (2) 관리자가 이미 취소된 요청을 승인·반려할 수 있어 인덱스는 CANCELED인데 가게 이미지가 실제로 교체된다.

- **취소 가능 조건은 `PENDING`만이다.** `IN_PROGRESS`(배달지역 조정)는 이미 외부(가맹본부)에 자료가 전달된 뒤라 플랫폼이 일방 취소하면 외부 절차와 시스템 상태가 어긋난다. 시도는 409 `SHOP_REQUEST_NOT_CANCELABLE`.
- **에러코드는 유형별이 아니라 통합 코드 하나를 쓴다.** 기존 `SHOP_IMAGE_CHANGE_REQUEST_NOT_PENDING`류를 재사용하지 않는다 — 취소는 통합 화면의 단일 동작이므로 프론트가 유형별 에러코드 N종을 알 필요가 없어야 한다.
- **상태값을 추가할 때는 그 enum의 종결 판정 가드를 전수 재점검한다.** `ShopDeliveryAreaAdjustmentRequest#reject()`의 종결 조건이 `COMPLETED`/`REJECTED`뿐이어서 `CANCELED`를 빠뜨리면 **관리자가 취소된 신청을 반려할 수 있다.** `!= PENDING` 형태의 가드는 값 추가에 자동으로 안전하지만, **값을 열거하는 가드는 그렇지 않다** — enum에 상수를 추가하면 `grep`으로 그 enum의 사용처를 전수 확인하고 exhaustive switch·열거형 가드를 함께 고친다.
- **부수효과 해제는 코드 추가 없이 자동이다**(이 설계의 이점) — 중복 차단·노출정지 차단·재신청 차단이 모두 "PENDING/OPEN 상태 조회"에 기반하므로 CANCELED가 되면 함께 풀린다.
- **취소 주체는 점주만이다.** 관리자 종결은 "반려"(사유 필수)로 표현해 사유 없는 취소와 섞지 않는다. 취소 동기화는 `rejectReason`을 비운다.
- **취소된 요청의 업로드 파일은 삭제하지 않는다**(첨부 이력 보존, 상세에서 계속 열람).
- **유형 분기는 domain의 취소 전용 도메인 서비스가 갖는다.** 취소 가능 조건이 애그리거트 불변식이므로 판정이 도메인에 있어야 하고, api 모듈에 두면 CommandService가 write 포트 2개를 알게 된다.
- **`VARCHAR(n)` status 컬럼에 상수를 추가할 때 길이를 확인한다.** `CANCELED`(8자)는 기존 `VARCHAR(20)`에 들어가 `ALTER`가 불필요했고 `schema.sql`의 허용값 주석만 갱신했다. 길이를 넘기면 DDL이 필요하며, 그때는 `docs/tasks/*.sql`로 작성해 사용자에게 적용을 요청한다.

reference 구현: `ApprovalStatus.CANCELED`·`DeliveryAreaAdjustmentStatus.CANCELED`, `ShopImageChangeRequest#cancel`·`ShopDeliveryAreaAdjustmentRequest#cancel`(+`reject` 종결 조건에 CANCELED 추가), 도메인 서비스 `backend/ceo-application/src/main/java/com/tastyhouse/application/shop/service/ShopRequestCancellationService.java`(유형 분기 — 유스케이스 분리 전 이름은 `ShopRequestCancelService`. 그 이름은 지금 이 도메인 서비스를 호출하는 유스케이스 서비스 `ShopRequestCancelService#cancelRequest`가 쓴다), 봉인 테스트 `ShopRequestCancellationServiceTest`(PENDING만 취소 / IN_PROGRESS 409 / 취소 후 재요청 가능 / 취소된 신청 반려 불가).

## 리포지토리 없는 순수 계산기의 입력은 `{도메인}Context` record로 묶는 규칙

**리포지토리를 주입받지 않고 넘겨받은 값만으로 판정하는 순수 계산기(`{도메인}Calculator`)의 입력은, 파라미터를 나열하지 않고 `{도메인}Context` record 하나로 묶어 받습니다.**

- **왜인가**: 순수 계산기는 입력이 늘어나는 방향으로만 자라는데(판정 근거가 추가될 때마다 파라미터가 하나씩 붙는다), 파라미터 나열은 개수가 늘수록 **위치 착오가 컴파일을 통과하는** 위험이 커집니다. 특히 `int`·`boolean`·`List` 같은 같은 타입이 여러 개면 순서를 바꿔도 컴파일되고 값만 조용히 뒤바뀝니다. record로 묶으면 호출부가 필드명으로 조립하게 되어 이 실수가 구조적으로 사라지고, 입력이 늘어도 시그니처는 하나만 바뀝니다.
- **적용 대상**: `@Service`/`@Transactional` 없이 리포지토리 주입 0개·인스턴스 상태 0개인 계산기. 리포지토리를 주입받는 도메인 서비스(`ShopDeliveryTipService` 등)는 대상이 아닙니다 — 그쪽은 입력이 식별자 몇 개로 좁습니다.
- **Context는 이미 해석된 값을 담습니다**: 좌표→거리 변환(`GeoDistance`), 날짜→공휴일 판정(`PublicHolidayCalendar`) 같은 조회·변환은 **호출부가 끝내고** 결과값만 담습니다. 이것이 계산기가 리포지토리도 시계도 갖지 않는 순수 함수로 남는 지점이며, Spring·DB 없이 단위 테스트할 수 있는 이유입니다.
- **`of(...)` 정적 팩토리를 함께 둡니다**(DTO 조립 규칙과 동일). 컬렉션 필드의 `null`은 compact constructor에서 빈 목록으로 정규화해, 계산기 본문에 null 분기를 남기지 않습니다.
- **출력도 항목별로 쪼갠 record로 돌려줍니다**: 총액만 반환하면 (1) 화면이 "기본 2,000 + 거리 1,500"처럼 근거를 보여줄 수 없고, (2) 금액 불일치 CS 때 어느 항목이 갈렸는지 추적할 수 없습니다.
- **기존 계산기에 소급 적용하지 않습니다**: 이 규칙만을 위해 재작성하지 않고, 그 계산기의 입력이 다음에 늘어날 때 함께 전환합니다. `ShopOperatingStatusCalculator`가 이 방식으로 전환된 선례입니다 — 파라미터 8개를 나열하던 상태로 두었다가, 주문유형별 주문가능 판정을 위해 `orderMethod`가 9번째 입력으로 추가되는 시점에 `ShopOperatingStatusContext`로 전환했습니다.

reference 구현: `ShopDeliveryTipCalculator#calculate(ShopDeliveryTipContext)` — 입력 11개를 record 하나로 묶고, 출력은 항목별 `ShopDeliveryTipBreakdown`(base/distance/region/schedule/holiday + total)으로 돌려줍니다. `ShopOperatingStatusCalculator#calculate(ShopOperatingStatusContext)` — 입력 9개(`List` 5개 연속)를 묶고, 출력은 상태에 사유를 동반한 `ShopOperatingStatusResult`(status + unavailableReason)로 돌려줍니다. 상태만 돌려주면 화면이 "왜 준비중인지"를 보여줄 수 없고 주문 거절 시 어느 조건에 걸렸는지 추적할 수 없으므로, 출력을 쪼개는 원칙이 여기에도 그대로 적용됩니다. `ScheduledOrderSlotCalculator#calculate(ScheduledOrderSlotContext)`도 같은 형태입니다.

> **전환 시 주의(실제 사례)**: `ShopOperatingStatusCalculator` 전환에서 진짜 위험은 파라미터 순서가 아니라 **재사용 지점의 입력 누락**이었습니다. `ScheduledOrderSlotCalculator`가 이 계산기를 재사용하면서 `orderMethod`를 넘기지 않으면 컴파일은 통과하지만(그 자리에 `null`을 넣으면 됨) 배달만 중지한 가게에서 포장 예약 슬롯까지 사라집니다. Context에 필드를 추가할 때는 **그 계산기를 재사용하는 모든 호출부가 새 필드를 채우는지** 확인하고, 각 호출부마다 회귀 테스트를 둡니다.
