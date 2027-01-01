# backend 개선점 분석 (2027-01-01)

backend 설계·코드 품질 관점의 개선점 12건입니다. 레이어 구조, 락, PG 승인 흐름은 촘촘했고, 남은 결함은 네 곳에 모여 있습니다.

- 규약이 검사하지 않는 **입력 사이의 관계** (B1, B2)
- **중간에 끊긴 운영 흐름** (B3, B4)
- **DB 인덱스와 유니크 제약** (B5, B7)
- **커넥션 점유** (B6)

읽기 전용 조사라 재현, 실행, EXPLAIN은 하지 않았습니다. 패키지 경로는 `backend/{모듈}/src/main/java/com/tastyhouse/…`를 줄여 적었습니다. 확신도 표기는 [README.md](README.md)의 "분석 조건"을 따릅니다.

## B1. 주문 접수가 상품의 가게 소속을 검사하지 않음

- **확신도**: 재확인 (HTTP 재현 없음)
- **근거**
  - `web-application/…/order/service/OrderPlacementService.java`의 `placeWithinIntRange`가 `orderProductValidationService.validate(toSelections(placement), orderMethod, now)`를 부르며 `shopId`를 넘기지 않습니다.
  - `web-application/…/product/service/OrderProductValidationService.java`의 `validateLine`은 존재, 노출, 품절, 가격, 옵션만 봅니다. 클래스 전체에 shop 참조가 0건입니다.
  - 검사에 쓸 `ProductShopLinkLoadPort#existsByProductIdAndShopId`는 이미 있지만 호출부는 ceo의 `ProductShopLinkService`뿐입니다.
  - `docs/domain/order.md`의 3단계 검증 목록에도 이 검사가 없습니다.
- **일어날 수 있는 상황**
  - A가게 `shopId`에 B가게 `productId`를 넣어도 접수됩니다.
  - 최소주문금액, 배달팁, 배달지역은 A 기준으로, 상품 가격은 B 기준으로 계산됩니다.
  - A 점주가 팔지 않는 메뉴가 A 주문으로 확정됩니다. 한 주문에 여러 가게 메뉴를 섞을 수도 있습니다.
- **개선 방향**
  - `validate`에 `shopId`를 넘기고 `PRODUCT_SHOP_LINK` 기준으로 검사합니다. `PRODUCT.shop_id`로 비교하면 불러온(N:M) 메뉴가 거절됩니다.
  - 통합 테스트를 추가하고 `order.md`에 규칙을 적습니다.
  - 배포 전에 링크 행이 없는 기존 메뉴가 있는지 확인합니다. 통합 테스트 시드에 링크 행이 없으면 기존 테스트가 깨질 수 있습니다.
- **주의**: `OrderProductValidationService`는 다른 세션이 수정 중인 미커밋 파일입니다.

## B2. 소셜 가입이 휴대폰 인증과 중복 검사를 하지 않음

- **확신도**: 재확인(`SocialSignUpRequest`에 인증 토큰 필드 없음). 500 응답은 `fetchOne` 동작과 핸들러 목록으로 판단한 추정.
- **근거**
  - 일반 가입은 `CredentialLoginService#signUp`에서 `verifySignUpTokens`로 SMS 토큰을 검증합니다.
  - 소셜 가입은 `web-api/…/SocialSignUpRequest`와 `AuthSocialSignUpCommand`에 SMS 토큰 필드가 없습니다. 요청의 `phoneNumber`를 `MemberRegistrationService#signUpSocial`이 그대로 저장합니다.
  - `docs/domain/member.md`는 중복 검사 생략을 의도로 적었지만, 같은 문서의 "탈퇴하지 않은 회원 사이에서 휴대폰번호는 중복될 수 없다"와 모순됩니다.
  - `PhoneLoginService#login`과 `SocialLoginService#linkAccount`는 `MemberPersistenceAdapter#findByPhoneNumberAndStatusNot`(`fetchOne`)을 씁니다.
- **일어날 수 있는 상황**
  - 기존 회원 번호로 소셜 가입하면 행이 2건이 됩니다. 원래 회원의 휴대폰 로그인과 소셜 연동이 `NonUniqueResultException`으로 실패합니다.
  - 미가입자 번호를 선점하면, 나중에 번호 주인이 휴대폰 로그인을 할 때 남이 만든 계정으로 들어갑니다.
  - 추천인 보상(양쪽 1,000P)도 번호 인증 없이 받을 수 있습니다.
- **개선 방향**: 소셜 가입에도 `smsVerifyToken`을 요구하고, 토큰에서 꺼낸 번호를 쓰며, 아이디·닉네임·번호 중복을 검사합니다. 프론트 변경이 필요합니다. 보안 관점은 [security.md](security.md)의 H1에 있습니다.

## B3. 환불 요청이 접수만 되고 처리할 방법이 없음

- **확신도**: 확인
- **근거**
  - `domain/…/payment/model/PaymentRefund.java`는 모든 필드가 final이고 상태 전이 메서드가 없습니다. 생성 시 항상 `PENDING`입니다.
  - admin·ceo·batch 모듈에는 `PaymentRefund` 참조가 없습니다.
  - `OrderStatus#allowedTargets`상 `PREPARING`과 `COMPLETED`는 취소로 갈 수 없어 관리자도 환불할 수 없습니다.
  - `docs/domain/payment.md`도 이 한계를 인정합니다.
- **일어날 수 있는 상황**
  - 조리 시작 후의 환불은 모두 토스 콘솔과 DB 수작업입니다. 콘솔에서 환불해도 우리 DB의 결제는 `COMPLETED`로 남습니다.
  - 신규 접수를 알리는 것은 `PaymentEventListener#onRefundRequested`의 INFO 로그 한 줄입니다.
- **개선 방향**
  - 1단계: 관리자 환불 목록과 상태 전이(수기 처리 기록)를 만듭니다.
  - 2단계: PG 부분취소를 연동합니다. 포인트·쿠폰 안분 정책을 먼저 정해야 합니다.

## B4. 결제 취소에 자동 대사가 없고, 종료 중 끊기면 로그도 남지 않음

- **확신도**: 대사 부재는 확인, graceful 설정 부재는 재확인. 프로세스 종료 시나리오는 추정.
- **근거**
  - `application-core/…/PaymentCancellationProcessor#cancel`은 선점 → PG 취소 → `applyInNewTx` 순서입니다.
  - batch의 `PaymentReconcileSchedulerService`는 `PENDING` 결제만 조회합니다. `payment.md`도 "취소 대사 배치는 없다"고 적었습니다.
  - Spring Boot가 3.2.4(`backend/build.gradle`)인데 어느 yml에도 `server.shutdown` 설정이 없습니다. 이 버전의 기본값은 immediate입니다.
- **일어날 수 있는 상황**
  - PG 취소 직후 배포나 재시작으로 프로세스가 죽으면 "환불됨 + DB는 결제 완료·주문 확정"이 됩니다. catch를 거치지 못하므로 `PG_DB_MISMATCH` 로그도 없습니다.
  - 가게가 조리를 시작하면 재취소가 `ALREADY_PREPARING`으로 막혀 복구 경로가 사라집니다.
- **개선 방향**
  - `cancel_claimed_until`이 만료됐는데 아직 `COMPLETED`인 결제를 batch가 `lookupCancellation`으로 확인하게 합니다. 정상 실패 경로는 리스를 해제하므로, 남은 만료 리스가 끊긴 취소의 표시입니다.
  - 취소 사유와 행위자는 현재 선점 시점에 저장되지 않으므로 함께 남깁니다.
  - `server.shutdown: graceful`을 설정합니다. 종료 대기 시간은 PG 최악값(약 30초)보다 길게 둡니다.

## B5. 자주 쓰는 조회 조건에 인덱스가 없음

- **확신도**: 인덱스 부재와 조회 조건은 확인. 실행 계획과 운영 DB의 실제 인덱스는 확인하지 못했습니다.
- **근거**: `backend/schema.sql`과 JPA 어댑터 대조

| 컬럼 | 쓰는 곳 | 영향 |
|---|---|---|
| `PAYMENT.pg_order_id` | `PaymentPersistenceAdapter#findByPgOrderId`, `#findByPgOrderIdForUpdate` | 승인 1건에 기본 3회(prepare·recordAttempt·apply) 조회 |
| `MEMBER.phone_number`, `nickname` | 휴대폰 로그인, 가입 중복 확인, 추천인 조회 | 로그인마다 조회 |
| `REVIEW.member_id` | `ReviewQueryAdapter#findMyReviews`, `#findReviewsByMemberId` 등 | 회원별 리뷰 조회 |
| `REVIEW.created_at` (단독) | `MemberReviewCountQueryAdapter` 기간 집계 | 랭킹 배치 |
| `SEARCH_KEYWORD_LOG.searched_at` | `SearchQueryAdapter#findTopKeywordsSince`, 오래된 로그 삭제 | 기존 인덱스는 `(keyword, searched_at)`라 기간 조건의 선두가 아님 |
| `SHOP.latitude/longitude`, `station_id` | `ShopSearchQueryAdapter` 지도·역 검색 | 가게 수가 적으면 영향 작음 |

- **왜 문제인가**: `pg_order_id`는 `infrastructure/jpa/AGENTS.md`에 DDL까지 제안돼 있으나 미적용입니다. 2단계 잠금으로 전체 잠금은 피했지만 1단계 조회의 전체 스캔은 남아 있습니다.
- **개선 방향**: 위 표의 앞 세 줄부터 적용합니다. 반대로 `idx_payment_order_id`, `idx_member_coupon_member_id`, `idx_review_like_review_id`, `idx_member_follow_follower_id`는 UNIQUE 인덱스와 선두 컬럼이 겹치므로 제거를 검토합니다.

## B6. 작은 커넥션 풀을 이중 점유하거나 외부 호출 중에 붙잡음

- **확신도**: 설정과 호출 위치는 확인. 풀 고갈은 Spring 동작에 근거한 추정이며 부하 재현은 하지 않았습니다. 운영 환경변수 값도 확인하지 못했습니다.
- **근거**
  - `infrastructure/mysql/…/application-mysql.yml`의 풀 기본값은 5, 대기 한도는 3초입니다.
  - `PaymentEventListener`와 `ReferralRegisteredEventListener`는 동기 `AFTER_COMMIT` + `REQUIRES_NEW`입니다. 바깥 커넥션을 반납하기 전에 두 번째 커넥션을 요구합니다.
  - 트랜잭션 안에서 외부를 호출하는 곳
    - 메일·SMS: `MailVerificationSendService`, `SmsVerificationSendService`, `AuthPasswordResetService`. DB에 쓴 뒤 발송합니다.
    - 소셜: `SocialLoginService#login`, `#linkAccount`, `#signUp`. OAuth를 호출합니다.
  - `infrastructure/javamail/…/application-javamail.yml`에 SMTP 타임아웃 설정이 없습니다. REST 호출은 연결 5초, 읽기 10초입니다.
- **일어날 수 있는 상황**
  - 취소나 현장완료 5건이 동시에 커밋되면 서로 두 번째 커넥션을 기다리다 모두 3초 뒤 실패할 수 있습니다. 혜택 정산은 batch가 재시도하므로 유실이 아니라 지연입니다.
  - 메일 서버가 멈추면 발송 요청 5건만으로 web-api 전체 DB 접근이 막힐 수 있습니다.
- **규약 충돌**: `backend/docs/conventions/domain-model.md`는 메일·SMS의 트랜잭션 내 발송을 롤백 의미 때문에 정당화하지만, 커넥션 점유 비용은 다루지 않습니다.
- **개선 방향**
  - SMTP connect/read/write 타임아웃을 먼저 넣습니다(설정 3줄).
  - 발송은 "저장 커밋 → 발송 → 실패 시 만료 처리"로, OAuth는 트랜잭션 밖 호출로 바꿉니다. 결제의 Executor 패턴이 선례입니다.
  - web-api 풀은 문서 권장값(10 이상)으로 올립니다.

## B7. "1건만" 규칙이 DB 제약 없이 조회 후 저장으로만 지켜짐

- **확신도**: 확인 (동시 요청 재현 없음)
- **근거**
  - `ReviewLifecycleService#register`는 `existsByOrderIdAndProductId` 확인 후 저장하지만, `REVIEW`에는 `(order_id, product_id)` UNIQUE가 없습니다.
  - `MemberRegistrationService#signUp`의 닉네임·번호 검사도 같은 구조이고 `MEMBER`에는 `username` UNIQUE만 있습니다.
  - `MemberProfileUpdateService#updateProfile`은 닉네임 중복을 검사하지 않습니다(`member.md`에 명시).
  - `ContendedStateLockRulesTest`의 `INSERT_ONLY` 목록이 이 메서드들을 락 검사에서 제외하므로 가드도 잡지 못합니다.
- **일어날 수 있는 상황**
  - 리뷰 등록 연타로 2건이 생겨 평점, 등급, 랭킹 집계가 부풀 수 있습니다.
  - 닉네임이 겹치면 추천인 조회 `findByNickname`(`fetchOne`)이 예외로 가입을 실패시킵니다.
- **개선 방향**
  - 기본배송지·대표번호에 쓴 "생성 컬럼 + UNIQUE" 방식을 확장합니다.
  - `REVIEW.product_id`에는 레거시 값 0이 많고 `order_id`는 NULL을 허용하므로 중복 데이터 점검이 먼저입니다.
  - `INSERT_ONLY` 항목마다 대응하는 UNIQUE 제약을 적게 하면 재발을 막을 수 있습니다.

## B8. 가게 사진 API가 전체 가게의 사진을 매번 읽음

- **확신도**: 확인
- **근거**: `web-application/…/ShopPhotoListQueryService#getShopPhotos(shopId)`가 `findAllPhotoCategoryImages()`를 부릅니다. `ShopMediaQueryAdapter`의 이 메서드에는 가게 조건도 limit도 없고 결과를 메모리에서 거릅니다. 공개 경로 `GET /api/shops/v1/{id}/photos`에서 쓰입니다.
- **왜 문제인가**: 가게 한 곳을 볼 때의 비용이 서비스 전체 사진 수에 비례합니다.
- **개선 방향**: 카테고리 id 목록을 받는 `findPhotoCategoryImages(Collection<Long>)`로 바꿉니다. `idx_shop_photo_category_image_category_id` 인덱스가 이미 있어 수정이 작습니다.
- **함께 볼 것**: 페이징 없는 누적 목록으로 `ReservationQueryAdapter#findReservationsByShopId`(점주), `#findReservationsByMemberId`, `PointQueryPort#findPointHistories`가 있습니다.

## B9. 배치 13개가 스레드 1개를 공유해 결제 대사가 밀릴 수 있음

- **확신도**: 설정은 확인. 25분은 최악값 계산.
- **근거**
  - `batch-module`의 `@Scheduled`는 13개이고 `spring.task.scheduling.pool.size` 설정이 없어 스레드가 1개입니다(`batch-module/AGENTS.md`도 인정).
  - `PaymentReconcileSchedulerService`는 건별 PG 조회를 최대 100건 순차로 합니다.
- **일어날 수 있는 상황**: PG 장애 때 건당 최대 15초면 한 주기가 최대 약 25분입니다. 그동안 혜택 정산, 추천 보상, 미결제 취소, 품절 해제가 모두 멈춥니다.
- **개선 방향**
  - 풀을 3~4로 늘리거나 결제 계열 전용 스케줄러를 둡니다. 동시에 돌게 되는 잡끼리의 잠금 순서 확인이 필요합니다.
  - 대사 한 주기에 시간 상한을 둡니다.
  - 실패 감지 수단은 [ops.md](ops.md)의 O5를 참조합니다.

## B10. 스키마가 적용됐는지 확인할 수단이 없음

- **확신도**: 확인. 엔티티 대조는 정규식 스크립트라 길이·정밀도 차이는 보지 않았고, 실제 DB도 조회하지 않았습니다.
- **근거**
  - 마이그레이션 도구 없이 `schema.sql` 한 벌이며, 변경 DDL은 커밋되지 않는 `docs/tasks/*.sql`에만 있습니다.
  - `docs/tasks/README.md`에는 "새 jar를 띄운 뒤 DDL 적용, 순서가 바뀌면 500"인 작업이 2건 있습니다.
  - `ddl-auto: validate`는 테이블·컬럼 누락을 잡지만 인덱스와 UNIQUE 누락은 잡지 못합니다.
- **왜 문제인가**: 최근 정합성을 UNIQUE 제약에 맡기는 추세인데, 그 제약이 환경에 없어도 앱은 정상 기동합니다.
- **엔티티 대조 결과**
  - 엔티티에는 있고 `schema.sql`에는 없는 테이블·컬럼은 찾지 못했습니다.
  - `REVIEW_PRODUCT` 테이블, `PAYMENT.cash_receipt_*` 2개, `TOSS_PAYMENT_RECORD` 10개 컬럼은 엔티티가 없습니다(`backend/AGENTS.md`에 기록된 잔재).
  - `MEMBER.birth_date`는 엔티티만 NOT NULL입니다.
- **개선 방향**: [ops.md](ops.md)의 O2에 최소안과 Flyway 도입 걸림돌을 적었습니다. 당장 어렵다면 기동 시 필수 UNIQUE·인덱스를 `information_schema`로 점검합니다.

## B11. 규칙 문서가 너무 커서 낡은 내용이 섞임

- **확신도**: 확인
- **규모**
  - backend의 `.md`는 51개, 약 2.7MB입니다. main 자바 소스 약 6.1MB의 45% 수준입니다.
  - `backend/application-core/AGENTS.md` 하나가 432KB, 2,803줄입니다. 글자 수 기준 약 85%가 결정 경위가 아닌 본문입니다.
- **확인한 낡은 내용**
  - `batch-module/AGENTS.md`는 트리거를 여러 곳에서 "12종"이라 하지만 실제는 13개입니다.
  - `application-core/AGENTS.md`가 없는 경로 `backend/application-core/…/crawling/bbq/BbqService.java`를 가리킵니다. 실제 위치는 batch-application입니다.
  - 상대 경로가 틀린 링크가 5개입니다(`application-core/AGENTS.md` 1개, `infrastructure/jpa/AGENTS.md` 4개).
  - 루트 `CLAUDE.md`의 `@DisplayName` 324개 파일은 현재 512개입니다.
  - B2의 `member.md` 내부 모순도 같은 유형입니다.
- **개선 방향**
  - 링크와 파일 경로 존재를 검사하는 스크립트를 CI에 넣습니다.
  - 바뀌는 개수는 본문에서 빼고 측정 명령만 남깁니다.
  - `application-core/AGENTS.md`는 컨텍스트별로 나눕니다. `backend/CLAUDE.md`를 나눈 선례가 있습니다.

## B12. 얇은 계층과 미사용 구현의 유지비

- **확신도**: 수치는 확인. 생산성 영향은 판단.
- **근거**
  - UseCase 인터페이스 596개와 구현 서비스 596개가 1:1입니다. 약 152개는 한 문장짜리 위임입니다(정규식 집계라 근사치). 포트는 317개입니다.
  - `infrastructure/mybatis`는 notice의 두 번째 구현으로 총 989줄이며, `@Primary`가 JPA 쪽이라 운영에서 주입되지 않습니다. notice 포트가 바뀔 때마다 두 벌을 고쳐야 합니다.
- **개선 방향**
  - MyBatis 모듈은 되돌릴 계획이 없으면 삭제합니다. 학습·시연 목적이면 앱 의존에서만 빼도 됩니다.
  - 1:1 분리는 최근 결정이라 되돌리기를 권하지 않습니다. 신규 단순 조회에 한해 한 UseCase에 관련 조회를 묶는 예외를 검토할 만합니다.

## 조사했지만 문제를 찾지 못한 영역

- **PG 승인 흐름**: PG 호출은 트랜잭션 밖이고, 멱등키, 결제→주문 잠금 순서, 금액 대조, 승인 대사가 갖춰져 있습니다.
- **쿠폰·포인트 경합**: 사용, 복원, 차감, 환급이 모두 `FOR UPDATE`를 거칩니다.
- **취소·적립 후처리**: 정산 행과 batch 재시도로 유실을 막습니다.
- **주문 금액 계산**: 서버가 재계산해 항목별로 대조하고 `Math.*Exact`로 오버플로를 막습니다.
- **비관적 락 조회 47곳**: 훑은 범위에서 인덱스 없는 컬럼으로 직접 잠그는 곳은 보이지 않았습니다.
- **가게·주문 목록의 N+1**: `ShopSearchQueryAdapter`와 `OrderQueryAdapter`는 id 묶음 조회로 처리합니다.
- **정지·탈퇴 회원 로그인**: `MemberTokenService#issue`가 공통으로 막습니다.

## 확인하지 못한 것

- 0원 주문(쿠폰·포인트 전액)의 온라인 결제 처리. `order.md`에 "이 결정의 범위 밖"이라고만 있습니다.
- 리뷰 삭제 시 `deleteWithChildren`이 이미지와 태그만 지웁니다. 좋아요, 댓글, 사장님 답글 행이 남는지는 더 보지 않았습니다.
- frontend 분석 중 발견: `MemberTokenService.refresh`와 `CeoTokenService.refresh`가 갱신 시 `getRefreshTokenTtl(false)`로 저장해, 30일 로그인 유지가 첫 갱신 후 7일로 줄어듭니다(`MemberTokenService`는 재확인).

## 권장 순서

1. 바로: B1, B2, B8, B6의 SMTP 타임아웃, B4의 graceful 설정
2. 다음: B5, B7(DDL과 데이터 점검 필요), B4의 취소 대사, B9
3. 계획 필요: B3, B10, B11, B12
