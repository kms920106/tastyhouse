# 보안 리뷰 (2027-01-01)

- **범위**: backend 4앱과 security-core, security-module, api-common, logging, 관련 infrastructure 모듈, frontend/{web,admin,ceo}
- **전체 위험도**: HIGH (Critical 0 / High 2 / Medium 9 / Low 8)
- **하지 않은 것**: 의존성 감사(`npm audit` 등)는 실행하지 않고 버전만 봤습니다. 실호출 재현도 없습니다.
- 확신도 표기는 [README.md](README.md)의 "분석 조건"을 따릅니다.

## 먼저 볼 결론

- `SensitiveFieldMasker` 미배선은 고쳐졌습니다. 비밀번호·토큰은 마스킹됩니다. 다만 이메일·이름·주소 등은 INFO 로그에 남습니다(M8).
- 점주·회원 IDOR는 추적한 경로에서 모두 막혀 있었습니다. 예외는 업로드 파일 ID입니다(M1).
- 결제 금액·소유권·중복 승인 방어는 탄탄합니다.
- 우선순위는 H1(소셜 가입 휴대폰 미검증)과 H2(로그인 rate limit 버킷 공유)입니다.

## High

### H1. 소셜 가입이 휴대폰·이메일 소유를 검증하지 않음

- **분류**: A07 / A04. 원격, 본인 소셜 계정 1개만 있으면 됨
- **확신도**: 재확인(`SocialSignUpRequest`에 인증 토큰 필드 없음). 운영 DB에 별도 UNIQUE가 있는지는 확인하지 못했습니다(schema.sql 기준).
- **근거**
  - `backend/web-api/.../auth/adapter/in/web/request/SocialSignUpRequest.java`: `phoneNumber`·`username`만 받고 `smsVerifyToken` 필드가 없음
  - `backend/web-application/.../auth/service/SocialLoginService.java#signUp` → `member/service/MemberRegistrationService.java#signUpSocial`: 인증 토큰 검증도, 아이디·닉네임·휴대폰 중복 검사도 없음. 일반 가입의 `#signUp`에는 둘 다 있음
  - `backend/schema.sql`의 `MEMBER`: `username`만 UNIQUE, `phone_number`에는 제약 없음
  - `backend/infrastructure/jpa/.../MemberPersistenceAdapter.java#findByPhoneNumberAndStatusNot`: `fetchOne()` 사용
  - `docs/domain/member.md`: 소셜 가입은 "중복 검사를 따로 하지 않는다"고 적혀 있지만, 같은 문서의 "탈퇴하지 않은 회원 사이에서 중복될 수 없다" 규칙과 충돌
- **공격 시나리오**
  - 이미 가입한 피해자의 번호로 공격자가 소셜 가입하면 같은 번호의 활성 회원이 2명이 됩니다. 이후 피해자의 휴대폰 로그인(`PhoneLoginService#login`)과 소셜 연결은 `fetchOne()` 다건 예외로 계속 실패합니다.
  - 아직 가입하지 않은 사람의 번호를 선점하면, 그 사람이 나중에 휴대폰 로그인할 때 공격자가 만든 계정으로 들어갑니다. 공격자는 소셜 로그인으로 같은 계정의 주소·주문을 봅니다(계정 사전 탈취).
- **수정 방향**: 가입 요청에 `smsVerifyToken`을 받고, 중복 검사와 DB 제약을 추가합니다. 탈퇴 회원 예외가 있으므로 활성 회원에만 값이 들어가는 생성 컬럼 UNIQUE가 맞습니다. 기존 중복 데이터를 먼저 점검합니다. `username`도 소셜 프로필의 검증된 이메일과 비교하거나 메일 인증 토큰을 요구합니다.

  ```java
  if (jwtTokenProvider.isInvalidSmsVerifyToken(smsVerifyToken))
      throw new ApplicationException(WebErrorCode.MEMBER_SIGNUP_PHONE_REQUIRED);
  if (!jwtTokenProvider.getPhoneNumberFromSmsVerifyToken(smsVerifyToken).equals(phoneNumber))
      throw new ApplicationException(WebErrorCode.MEMBER_PHONE_MISMATCH);
  if (memberLoadPort.existsByPhoneNumberAndStatusNot(phoneNumber, MemberStatus.DELETED))
      throw new ApplicationException(WebErrorCode.MEMBER_PHONE_ALREADY_REGISTERED);
  ```

### H2. web·admin의 IP 기준 rate limit이 전 사용자 공용 버킷이 됨

- **분류**: A04 / A07. 원격, 비인증
- **확신도**: 재확인(`getRemoteAddr()` 사용, `X-Forwarded-For` 전달은 ceo뿐). 실제 영향 범위는 Next 인스턴스 수와 배포 구성에 따라 달라지며 확인하지 못했습니다.
- **근거**
  - `backend/api-common-module/.../RateLimitAspect.java#resolveClientIp`: `getRemoteAddr()`를 키로 사용
  - 로그인은 Next 서버(Server Action)가 backend를 호출하는데, `frontend/web/src/lib/api.ts#getRequestHeaders`와 `frontend/admin/src/api/shared/client.ts`는 `X-Forwarded-For`를 전달하지 않음
  - ceo만 `getForwardedClientHeaders`로 전달함. admin 누락은 `backend/api-common-module/AGENTS.md` 결정 0082에 "후속 과제"로 적혀 있지만 web 누락은 거기서 찾지 못함
- **공격 시나리오**: 공격자가 web 로그인 폼으로 분당 10회 실패 요청을 보내면 같은 Next 서버를 거치는 모든 회원의 로그인이 429가 됩니다. 가입, 휴대폰·소셜 로그인, 비밀번호 재설정(분당 5회), 검색(분당 30회)도 같은 방식으로 막힙니다. 공격이 없어도 이용자가 늘면 정상 사용자끼리 차단됩니다.
- **수정 방향**: ceo의 `getForwardedClientHeaders`를 web·admin에도 적용합니다. Next는 반드시 append 모드 ALB 뒤에 둬야 합니다. 직접 노출되면 위조 값이 채택됩니다. 로그인에는 계정(username) 기준 제한도 함께 둡니다. 지금은 3앱 모두 IP 기준뿐이라 IP를 분산한 대입을 막지 못합니다.

  ```ts
  const h = await headers()
  const xff = h.get('x-forwarded-for') ?? h.get('x-real-ip')
  if (xff) requestHeaders['X-Forwarded-For'] = xff
  ```

## Medium

### M1. 업로드 파일 ID에 소유자 개념이 없어 남의 파일 URL을 얻을 수 있음 (IDOR)

- **분류**: A01. 회원 로그인 필요
- **확신도**: URL 획득까지 확인. 파일이 실제로 열리는지는 추정입니다. URL이 토큰 없는 `?alt=media`라 공개 읽기 규칙을 전제하는 것으로 보이지만, Firebase Storage 규칙이 저장소에 없습니다.
- **근거**
  - `schema.sql`의 `UPLOADED_FILE`에 업로더 컬럼 없음(ID는 순차 증가)
  - `backend/web-application/.../member/service/MemberProfileUpdateService.java#updateProfile`이 `profileImageFileId`를 검증 없이 저장
  - `MemberQueryAdapter#findMemberWithProfileImageById`가 그 파일의 URL을 만들어 반환
  - 리뷰 이미지(`ReviewLifecycleService#saveImages`)와 버그 신고 첨부도 검증 없이 ID를 연결
- **공격 시나리오**: 프로필 이미지 ID를 1씩 바꾸고 내 프로필을 조회하면, 점주가 낸 배달지역 조정 동의서(`ShopDeliveryAreaAdjustmentOwnerCreateService`)나 매장 가격표의 URL을 얻습니다. 파일명 UUID의 추측 방지 효과가 사라집니다.
- **수정 방향**: 업로더 유형·ID와 용도를 저장하고, 연결 시점에 본인 파일인지 검사합니다. 민감 문서는 비공개 버킷과 만료형 서명 URL로 분리합니다.

### M2. 비밀번호를 바꿔도 기존 세션이 살아 있음

- **분류**: A07
- **확신도**: 확인
- **근거**: `AuthPasswordResetService#resetPassword`와 `MemberVerifiedPasswordUpdateService` → `MemberPasswordUpdateService#updatePassword`에 토큰 폐기 호출이 없음. `RefreshTokenRepository#delete`는 로그아웃·탈퇴·갱신 거부 때만 호출됨. 재설정 토큰(JWT, 15분)도 1회용이 아님
- **공격 시나리오**: 탈취된 계정의 주인이 비밀번호를 재설정해도, 공격자는 refresh token을 계속 회전시키며 접속을 유지합니다.
- **수정 방향**: 변경 성공 시 `refreshTokenRepository.delete(username)`을 호출하고, 회원별 `tokenValidAfter`보다 먼저 발급된 access token을 거절합니다. 재설정 토큰은 jti를 Redis에 기록해 1회만 쓰게 합니다.

### M3. 소셜 로그인 콜백이 `state`를 검증하지 않음 (로그인 CSRF)

- **분류**: A07
- **확신도**: 재확인(kakao 콜백에 `state` 없음, naver는 존재만 확인)
- **근거**: `frontend/web/src/app/auth/login/_lib/socialLoginHandlers.ts`에서 카카오는 `state`가 없고, 네이버·애플은 만들기만 하고 저장하지 않음. `auth/callback/naver/route.ts`는 존재 여부만 확인하고, kakao·apple은 읽지도 않음. 미들웨어의 Origin 검사는 GET 콜백을 통과시킴
- **공격 시나리오**: 공격자가 자기 인가 코드가 든 콜백 URL을 피해자에게 열게 하면 피해자가 공격자 계정으로 로그인됩니다. 이후 입력한 주소·주문이 공격자에게 보입니다.
- **수정 방향**: 서버에서 `state`를 만들어 짧은 수명의 HttpOnly 쿠키에 저장하고 콜백에서 비교 후 삭제합니다. 애플은 cross-site POST라 쿠키를 `SameSite=None; Secure`로 둬야 합니다.

  ```ts
  const saved = (await cookies()).get('th_web_oauthState')?.value
  if (!saved || saved !== searchParams.get('state')) return NextResponse.redirect(authFailedUrl)
  ```

- **부수 발견(기능)**: 미들웨어 `validateCsrfOrigin`은 Origin이 `https://appleid.apple.com`인 애플 콜백 POST를 403으로 막을 것으로 보입니다(추정, 실호출 없음).

### M4. SMS·메일 발송과 재설정 코드 검증의 제한 축이 부족함

- **분류**: A04
- **확신도**: 확인. WAF 등 앞단 방어는 확인하지 못했습니다.
- **근거**
  - `SmsVerificationApiController`, `MailVerificationApiController`의 발송 제한은 번호·이메일당 하루 5회뿐이고 IP·전체 한도가 없음
  - `AuthPasswordResetApiController#requestPasswordReset`은 IP 기준 분당 5회뿐이고 계정당 발송 한도가 없음. 검증은 아이디당 5분 10회
- **공격 시나리오**: 번호를 바꿔가며 비인증 발송을 반복하면 SMS 비용이 계속 발생합니다. 재설정은 여러 계정의 코드를 계속 새로 발급받아 코드당 5회씩 대입할 수 있어, 계정 하나의 성공률은 낮지만 대상 수만큼 누적됩니다.
- **수정 방향**: 발송에 IP 한도와 전체 일일 상한을 더하고 필요하면 CAPTCHA를 둡니다. 재설정에는 계정당 일일 발송 한도를 둡니다. `@RateLimit`을 여러 개 붙일 수 있게 `@Repeatable`로 확장하는 방법이 있습니다. IP 한도는 H2를 먼저 고쳐야 효과가 있습니다.

### M5. Next.js 3개 앱에 보안 헤더가 없음

- **분류**: A05
- **확신도**: 확인. CDN·ALB에서 헤더를 붙이는지는 확인하지 못했습니다.
- **근거**: `frontend/web/next.config.ts`, `frontend/{admin,ceo}/next.config.mjs`에 `headers()`가 없고, CSP·X-Frame-Options·HSTS 검색 결과 0건
- **공격 시나리오**: admin·ceo 화면을 iframe에 넣는 클릭재킹이 가능할 수 있고, XSS가 생기면 막아줄 2차 방어선이 없습니다. 쿠키가 SameSite=Lax라 타 사이트 iframe에는 인증 쿠키가 실리지 않으므로, 클릭재킹은 같은 사이트의 하위 도메인 등으로 제한됩니다.
- **수정 방향**: `frame-ancestors 'none'`, `nosniff`, `Referrer-Policy`, HSTS를 먼저 넣고, CSP는 Report-Only로 시작합니다.

  ```js
  async headers() {
    return [{ source: "/:path*", headers: [
      { key: "Content-Security-Policy", value: "frame-ancestors 'none'" },
      { key: "X-Content-Type-Options", value: "nosniff" },
      { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
      { key: "Strict-Transport-Security", value: "max-age=31536000" },
    ]}];
  }
  ```

### M6. 지원이 끝난 Spring Boot 3.2.4 사용

- **분류**: A06
- **확신도**: 버전은 확인. 개별 CVE 해당 여부와 지원 종료 시점은 추정(감사·네트워크 확인 없음).
- **근거**: `backend/build.gradle`. netty, jackson, httpclient5 등은 개별 override했지만 Spring Framework·Spring Security·내장 Tomcat은 override가 없어 3.2.4 BOM 버전 그대로임. springdoc도 2.3.0
- **위험**: 이 구성에서 바로 악용되는 특정 CVE는 확인하지 못했습니다. OSS 보안 패치가 더 나오지 않는 것이 위험의 본질입니다.
- **수정 방향**: 지원 중인 Boot 버전으로 올리고, 그 뒤 불필요해진 `ext[...]` override를 정리합니다. CI에 의존성 스캔을 추가합니다([ops.md](ops.md)의 O7).

### M7. web의 Next.js가 15.5.12로 다른 앱보다 뒤처짐

- **분류**: A06
- **확신도**: 버전은 확인. 취약점 해당 여부는 추정.
- **근거**: `frontend/web/package-lock.json`은 next 15.5.12, admin·ceo는 16.2.9
- **수정 방향**: `npm audit`로 확인하고 15.5.x 최신 패치로 올립니다.

### M8. 개인정보가 INFO 로그에 평문으로 남음 (마스킹 배선 자체는 해결됨)

- **분류**: A09
- **확신도**: 확인
- **해결된 부분**: `ApiLoggingAspect`(`[BODY]`)와 `ApiLoggingFilter`(`[REQUEST BODY]`, `[RESPONSE BODY]`) 모두 `SensitiveFieldMasker`를 거칩니다. 커밋 `0e6efd3b5`에서 필터 본문 마스킹까지 적용됐습니다. 필터 본문 로그는 DEBUG에서만 나오고, p6spy 기본 포맷에도 바인딩 값이 없습니다.
- **남은 근거**
  - `[BODY]`는 기본 INFO로 계속 출력됨. `application-logging.yml`의 "기본 INFO(바디 로그 없음)" 주석은 필터에만 맞음
  - 마스킹 목록에 없는 필드: `username`(이메일 형식), `fullName`, `birthDate`, `roadAddress`, `lotAddress`, `detailAddress`, `ordererName`
  - 직접 출력: `SmsVerificationConfirmService`, `SmsVerificationEventListener`(휴대폰), `MailVerificationConfirmService`, `MailVerificationEventListener`, `MemberEventListener`, `AuthPasswordResetService`(이메일), `RateLimitAspect`(한도 초과 시 키에 번호·이메일)
- **공격 시나리오**: 로그 수집 시스템 접근 권한만으로 회원 실명·생년월일·주소를 모을 수 있습니다.
- **수정 방향**: `[BODY]`를 DEBUG로 내리고 위 필드를 마스킹 목록에 추가합니다. 직접 로그는 회원 ID나 부분 마스킹 값으로 바꿉니다.

### M9. 관리자 권한이 사실상 단일 등급

- **분류**: A01
- **확신도**: 권한 구성과 정화 없는 렌더링은 확인. 의도된 운영 정책인지는 확인하지 못했고, 약관 저장 경로의 서버 측 정화 여부는 끝까지 추적하지 않았습니다.
- **근거**: admin-api의 변경 엔드포인트 약 130개 중 `@PreAuthorize`는 `AdminApiController`의 계정 생성 1건뿐이고, 나머지는 `SecurityConfig`의 `hasAnyRole("ADMIN","SUPER_ADMIN")`만 적용. 포인트 지급·차감(`PointApiController`), 회원 정지·탈퇴, 약관 변경도 일반 ADMIN이 가능
- **공격 시나리오**: 일반 관리자 계정 하나가 탈취되면 포인트 지급과 약관 HTML 변경까지 가능합니다. 약관 본문은 web에서 정화 없이 렌더링되므로(`frontend/web/src/components/ui/HtmlContent.tsx`, `AuthSignupContent.tsx` 등의 `dangerouslySetInnerHTML`) 전 회원 대상 저장형 XSS로 이어질 수 있습니다.
- **수정 방향**: 금전·회원 제재·약관은 `@PreAuthorize("hasRole('SUPER_ADMIN')")`나 세분화된 권한으로 제한하고, 약관 HTML은 저장 또는 렌더링 시 허용 태그만 남기게 정화합니다.

## Low

| # | 내용 | 근거 | 수정 방향 | 확신도 |
|---|---|---|---|---|
| L1 | ceo 토큰 갱신 경로가 JWT 쿠키를 HttpOnly·Secure·SameSite 없이 심음. 로그인 때 access·refresh 만료를 같게 잡아 이 분기는 드물게만 실행됨 | `frontend/ceo/src/proxy.ts#proxy`의 `res.cookies.set` 3건 | `httpOnly: true, secure: 운영, sameSite: "lax"` 추가 | 재확인 |
| L2 | 로그인 후 `callbackUrl`을 검증 없이 `router.push`. 피싱 사이트로 이동 가능 | `frontend/{admin,ceo}/src/app/(main)/auth/_components/login-form.tsx` | `/`로 시작하고 `//`·`/\`가 아닌 경로만 허용 | 미검증은 확인, 외부 이동 동작은 추정 |
| L3 | 회원 정지·점주 비활성화 후에도 access token이 최대 1시간 유효. admin만 요청마다 역할을 재검증 | `JwtAuthenticationFilter`, web·ceo `SecurityConfig`. 결제 승인에는 `MemberActiveLockService` 별도 방어 있음 | M2의 무효화 시각 검사로 함께 해결 | 확인 |
| L4 | 회전된 옛 refresh token이 다시 쓰여도 거절만 하고 세션 전체를 폐기하지 않음. 조회와 저장이 원자적이지 않음 | `MemberTokenService#refresh`와 admin·ceo 동일 구조 | 재사용 감지 시 전체 폐기, Redis Lua로 비교 후 교체 | 확인 |
| L5 | 업로드가 클라이언트가 보낸 Content-Type과 확장자만 검사. 둘의 일치와 실제 바이트는 미검사. HTML·SVG는 허용 목록에 없어 영향은 작음 | `application-core/.../FileUploadService.java#validate` | 매직 바이트 검사, 이미지 재인코딩 | 확인 |
| L6 | 비인증 로그 수집 API에 크기·횟수 제한이 없어 로그 오염·폭주 가능. admin·ceo `proxy.ts`도 POST는 통과 | `frontend/{web,admin,ceo}/src/app/api/logs/route.ts` | 본문 크기·횟수 제한, 필드 길이 절단 | web·admin 확인, ceo는 본문 미열람 |
| L7 | 경로 검사가 구분자 없는 `startsWith(uploadDir)`라 `upload-xxx` 같은 형제 폴더의 이미지를 읽을 수 있음. 이미지 확장자로 제한됨 | `frontend/web/src/app/api/files/route.ts` | `uploadDir + path.sep`로 비교. 레거시면 제거 | 확인 |
| L8 | 가입 여부 열거: 휴대폰 중복 확인 API가 비인증이고 rate limit 없음. 가입용 메일 발송도 "이미 등록된 이메일"을 알려줌 | `PublicPaths`의 `/api/members/v1/phone/availability`, `MailVerificationService#issueForSignUp` | 휴대폰 확인을 SMS 인증 뒤로 옮기거나 IP 제한 추가 | 확인 |

## 부수 발견 (보안 아님, 기능 결함 의심)

내 정보에서 휴대폰 번호 변경이 항상 실패할 것으로 보입니다. `MemberAuthService#verifyPhoneToken`이 토큰 subject를 회원 ID로 비교하는데, `MemberJwtTokenProvider#createSmsVerifyToken`은 subject에 휴대폰 번호를 넣습니다. 정적 분석 결과이며 실호출은 하지 않았습니다.

## 확인했고 안전했던 항목

- **점주 인가**: `ceo-application` 서비스 전반이 `ShopOwnershipValidator`를 호출합니다. 하위 ID(예약, 리뷰·답글, 공지, 상품, 이미지, 옵션, 영업시간, 배달지역, 전화번호, 영업정지, 현장결제, 답글 문구)도 매장·점주 소속을 다시 확인합니다. 본문을 직접 읽은 것은 약 40개이고 나머지는 호출 여부만 검색했습니다.
- **회원 인가**: 주문 상세, 결제 조회·환불, 배송지 수정·삭제, 리뷰 작성정보·블라인드 동의에서 소유권 비교를 확인했습니다. `getRefund(refundId)`에는 소유자 인자가 없지만 방금 만든 환불 ID로만 호출돼 안전합니다. 쿠폰은 `memberId`가 주문 서비스로 전달되는 것까지만 봤습니다.
- **결제**: 주문 금액을 서버가 재계산해 모든 항목을 대조합니다(`OrderPlacementService`). 승인 전 금액·소유권 확인, PG 승인 금액 재대조, 행 잠금, 멱등키, 불명확한 응답의 재조회까지 있습니다(`PaymentConfirmationService`, `PgPaymentConfirmService`). 웹훅 엔드포인트는 없습니다.
- **JWT**: 서명·만료·토큰 타입을 검증하고, 앱별 시크릿이 분리돼 있으며 기본값이 없습니다. 로그아웃 시 access는 블랙리스트, refresh는 삭제됩니다. 갱신 시 회전하고 계정 상태도 재확인합니다.
- **쿠키·CSRF·CORS**: L1 외에는 HttpOnly, 운영 Secure, SameSite=Lax입니다. backend는 Bearer 헤더만 받으므로 CSRF 비활성화가 타당합니다. CORS는 명시적 origin 목록입니다.
- **인증번호**: SecureRandom 6자리, 5분 만료, 5회 실패 시 폐기, 행 잠금을 적용합니다.
- **소셜 토큰**: 페이스북은 `app_id`, 애플은 서명·iss·aud·exp를 검증합니다.
- **인젝션**: MyBatis `${}` 0건. 네이티브 SQL은 상수 문자열 2건이고 사용자 입력을 이어붙인 곳은 찾지 못했습니다.
- **SSRF**: 외부 URL을 받는 곳은 배치의 `RemoteImageDownloader`뿐이며 API 사용자 입력 경로는 없습니다.
- **시크릿**: 추적 파일에서 실제 키를 찾지 못했습니다. 걸린 것은 테스트용 `application-integration.yml`의 값과 `CrossAppEnvironment.java`의 PEM 생성 코드뿐입니다. `.env`류는 git 제외 상태입니다. `NEXT_PUBLIC_*`은 클라이언트 키·공개 ID·URL뿐입니다.
- **설정**: actuator 의존성이 없고 Swagger는 기본 꺼짐입니다. admin·ceo 공용 핸들러는 500에 고정 문구만 반환합니다(web 전용 핸들러는 본문을 열지 않았습니다). 관리자 시드 비밀번호가 미설정이면 기동이 실패합니다.

## 권장 순서

1. H1, H2
2. 수정이 작은 L1, L2, M2, M5
3. M1, M3, M4, M8
4. M6, M7 업그레이드와 M9 권한 정책 결정
