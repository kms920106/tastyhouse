# frontend 개선점 분석 (2027-01-01)

frontend 3개 앱(`web` 사용자, `admin` 관리자, `ceo` 점주)의 개선점 12건입니다. 가장 급한 것은 web과 backend의 API 계약이 이미 어긋나 있다는 점입니다(F1).

- 개수는 `git ls-files` / `git grep` 대상 파일 기준이며 node_modules와 .next는 뺐습니다. F3만 설치된 Next 소스를 확인했습니다.
- 앱 실행, 빌드, 타입체크, API 호출은 하지 않았습니다. 모두 코드 대조 결과입니다.
- 확신도 표기는 [README.md](README.md)의 "분석 조건"을 따릅니다.

## F1. [CRITICAL] web 회원가입·휴대폰 인증·이메일 인증이 없는 경로와 필드명을 씀

- **확신도**: 경로 불일치는 재확인, 필드·헤더는 확인. 실제 404 응답은 호출해 보지 않았습니다.
- **근거**

| 기능 | frontend | backend |
|---|---|---|
| 휴대폰 인증 | `/api/phone-verifications`, 응답 `phoneVerifyToken` | `/api/sms-verifications`, `smsVerifyToken` |
| 이메일 인증 | `/api/email-verifications`, 응답 `emailVerifyToken` | `/api/mail-verifications`, `mailVerifyToken`(가입 시 `@NotBlank`) |
| 가입 | `POST /api/auth/signup` | `POST /api/auth/v1/signup` |
| 휴대폰 로그인·소셜 연동 | 본문 `phoneVerifyToken` | 본문 `smsVerifyToken` |
| 휴대폰 번호 변경 | 헤더 `X-Phone-Verify-Token` | 헤더 `X-Sms-Verify-Token` |

  - frontend 파일: `frontend/web/src/domains/{phone-verification,email-verification,auth,member}/*.repository.ts`, `frontend/web/src/domains/auth/auth.dto.ts`
  - backend 파일: `SmsVerificationApiController`, `MailVerificationApiController`, `AuthApiController`, `SignUpRequest`, `PhoneLoginRequest`, `MemberMeAccountApiController`(모두 `backend/web-api`)
  - backend web-api main에 `@JsonAlias`/`@JsonProperty`는 0건입니다.
  - 경로만 고쳐도 `frontend/web/src/hooks/usePhoneAuth.ts`가 `phoneVerifyToken`이 비어 있다고 보고 오류 토스트를 띄웁니다.
- **왜 문제인가**: 신규 가입, 휴대폰 로그인, 소셜 연동, 번호 변경이 막힙니다.
- **개선 방향**: 경로, 필드, 헤더를 backend에 맞춰 한꺼번에 수정하고 `/task-verify`로 실호출을 확인합니다.

## F2. [HIGH] 그 밖의 계약 드리프트 — 손으로 옮긴 DTO와 자동 검사 부재

- **확신도**: 확인. 필드 대조는 이름이 같은 타입만 가능했습니다(web 94/164, admin 96/178, ceo 117/189). 나머지에 불일치가 더 있을 수 있습니다.
- **근거**: `*.dto.ts`는 web 24개, admin 18개, ceo 12개이고 export된 타입은 169 / 211 / 224개입니다(`grep -hE '^export (interface|type)'`). package.json에 OpenAPI 타입 생성 도구가 없습니다. backend에는 springdoc이 이미 있습니다.
- **확인한 불일치**
  - **주문 요청사항 유실**: 결제 화면이 `request`를 보내지만 backend `OrderCreateRequest`에 필드가 없고 `backend/schema.sql`의 `ORDERS`에도 컬럼이 없습니다. 알레르기 요청 같은 내용이 점주에게 전달되지 않습니다.
  - **admin 주문 상세 옵션명**: 화면은 `groupName`을 읽는데 응답은 `optionGroupName`이라 "undefined: 옵션명"으로 보입니다. React key도 `undefined-undefined`로 겹칩니다(`order-detail-sheet.tsx`).
  - **web 로그인 유지**: `frontend/web/src/actions/auth.ts`의 로그인이 `rememberMe`를 보내지 않습니다. 쿠키는 30일인데 refresh token은 7일입니다.
  - **admin 상품 수정**: 폼에 `rating`·`reviewCount` 입력이 있지만 수정 API는 받지 않습니다.
  - **없는 API 호출**: web 일회용컵 보증금 안내 `/api/policies/v1/cup-deposit/latest`, ceo `/api/shops/v1/amenity-categories`.
- **왜 문제인가**: `as T`로 단언하므로 타입체크가 통과하고, 결함은 화면에서만 드러납니다.
- **개선 방향**: 위 항목을 먼저 고칩니다. 그다음 springdoc 스펙에서 타입을 생성하거나, 최소한 경로·필드 대조를 CI에 둡니다. 요청사항은 backend 저장 기능까지 필요합니다.

## F3. [HIGH] admin 전체와 ceo 7개 오류 화면의 "다시 시도" 버튼이 동작하지 않음

- **확신도**: `retry` prop 호출은 재확인(admin 표본). Next가 이 prop을 넘기지 않는다는 부분은 확인. 클릭 재현은 하지 않았습니다.
- **근거**: `error.tsx`가 `retry` prop을 받아 `retry()`를 호출합니다(admin 20/20, ceo 7/13, `git grep "retry:"` 27건). 설치된 Next 16.2.9의 `error-boundary.js`는 `reset`과 `unstable_retry`만 넘깁니다. ceo의 나머지 6개는 `reset`을 씁니다.
- **왜 문제인가**: 누르면 `undefined` 호출로 TypeError가 납니다. 조회 실패 후 새로고침 외의 복구 수단이 없습니다.
- **개선 방향**: 공통 `RouteError` 컴포넌트로 합칩니다. Server Component 재조회가 필요하므로 `reset`만으로는 부족할 수 있습니다. `unstable_retry` 또는 `router.refresh()` + `reset()`을 검토합니다.

## F4. [HIGH] 결제하기 버튼에 중복 클릭 방지가 없고, 주문 생성 제한 시간이 3초

- **확신도**: timeout 3초는 재확인, 가드 부재는 확인. 실제 중복 주문 발생은 추정입니다(backend 중복 방지는 에러코드 검색만 했습니다).
- **근거**
  - `ShopOrderCheckoutContentClient.tsx`의 `handlePayment`에 진행 중 상태가 없고 `PaymentActionBar.tsx`는 `disabled`를 넘기지 않습니다.
  - `frontend/web/src/lib/api.ts`의 기본 timeout은 3000ms이고 바로 아래에 `30000` 줄이 주석으로 남아 있습니다(admin·ceo는 30000).
  - 개별 timeout은 결제 승인·취소 2곳뿐입니다. 주문 생성, 결제 생성, 파일 업로드는 3초입니다.
  - 주문 상세·완료 화면은 `if ((error && status === 404) || !data) notFound()`라서 시간 초과도 404로 보입니다.
- **왜 문제인가**: 서버가 주문을 만든 뒤 화면만 실패하면 사용자가 다시 눌러 주문이 중복될 수 있습니다. 쿠폰과 포인트는 주문 시점에 차감됩니다(`docs/domain/order.md`).
- **개선 방향**: 진행 중 잠금을 추가하고, 쓰기·업로드 timeout을 늘리고, 주문 생성에 멱등키를 둡니다. `status === 0`은 "결과 확인 중"으로 분리합니다.

## F5. [HIGH] 세 앱의 세션 갱신이 서로 다르고 모두 빈틈이 있음

- **확신도**: 확인. web 동시 갱신 경합은 추정(재현 없음).
- **근거**: access JWT는 세 API 모두 1시간입니다(`application.yml`).
  - **admin**: 쿠키는 7/30일인데 `refreshAction`을 호출하는 곳이 없습니다(정의만 있음). 1시간 뒤 401로 로그인 화면에 갑니다.
  - **ceo**: `proxy.ts`는 access 쿠키가 없을 때만 갱신하는데, 두 쿠키의 수명이 같아 갱신 경로에 사실상 들어가지 않습니다. 결과는 admin과 같습니다.
  - **web**: 만료를 제대로 판별하지만, backend 5xx나 네트워크 오류에도 토큰 쿠키를 지웁니다. refresh token은 갱신 때마다 교체되므로 동시 요청 중 늦은 쪽이 거절되고 쿠키가 지워질 수 있습니다.
- **왜 문제인가**: 관리자와 점주는 작성 중이던 폼을 잃을 수 있고, web은 일시 장애가 로그아웃이 됩니다.
- **개선 방향**: web의 JWT 만료 판별을 공통화하고, 401일 때만 쿠키를 지우며, 동시 갱신을 합칩니다. ceo 갱신 경로의 쿠키 속성은 [security.md](security.md)의 L1을 함께 고칩니다.

## F6. [HIGH] 홈과 지도에 노출된 "리뷰 작성"이 미구현 화면으로 감

- **확신도**: 확인
- **근거**: `QuickReviewLink`가 홈과 `/map`에서 `/reviews/create`로 연결합니다. `ReviewCreateSubmitButton.tsx`는 `TODO: 리뷰 생성 API 연동`과 함께 "준비 중" 토스트만 띄웁니다. 같은 `page.tsx`에는 동작 없는 뒤로가기 버튼과 `console.log`가 있습니다.
- **왜 문제인가**: 사진과 글을 다 쓴 뒤에야 등록할 수 없음을 압니다.
- **개선 방향**: 구현 전까지 진입 링크를 숨기거나, 정상 구현된 `/orders/reviews/create`로 유도합니다.

## F7. [HIGH] 자동 테스트가 사실상 없고, 있는 e2e도 낡음

- **확신도**: 확인 (테스트 실행 없음)
- **근거**
  - 단위 테스트 0개. e2e는 web에만 5개 파일, `test(` 17건입니다.
  - 인증 셋업과 접근성 테스트가 `/login`으로 가지만 실제 경로는 `/auth/login`이고 리다이렉트 설정도 없습니다. 셋업에 의존하는 `chromium`·`mobile-chrome` 프로젝트가 함께 막힙니다.
  - `frontend/web/.github/workflows/e2e.yml`은 수동 실행 전용이고, GitHub이 인식하지 않는 위치입니다. 루트에는 `backend-integration.yml`만 있습니다.
  - admin·ceo는 `test:e2e` 스크립트가 있지만 `e2e/` 디렉터리가 없습니다.
- **왜 문제인가**: F1~F3 같은 결함을 걸러낼 장치가 없습니다.
- **개선 방향**: `tsc --noEmit`과 lint를 CI에 먼저 넣습니다([ops.md](ops.md)의 O1). 이어 `paymentCalculation.ts`, `cart.ts`, zod 스키마의 단위 테스트와 가입·주문 e2e를 추가합니다.

## F8. [MEDIUM] admin의 약 27%가 템플릿 데모 코드이고 메뉴에 그대로 노출됨

- **확신도**: 확인
- **근거**: chat, mail, crm, finance, logistics, `(legacy)`, users, roles, auth v1/v2 등 19개 디렉터리 149파일 19,001줄 / 전체 69,514줄(`wc -l`). `@/api`·`@/feature` import는 0건입니다. `sidebar-items.ts`에 연결돼 있고, `/dashboard`는 데모인 `/dashboard/default`로 이동합니다.
- **왜 문제인가**: 관리자가 가짜 지표를 실제로 오인할 수 있고, "Users"·"Roles"는 실제 기능처럼 보입니다.
- **개선 방향**: 메뉴와 첫 화면부터 바꾸고 디렉터리를 삭제합니다. 이후 `d3-geo`, `topojson-client` 등 데모 전용 의존성을 정리합니다.

## F9. [MEDIUM] admin과 ceo가 공유 패키지 없이 복제돼 있고 이미 갈라짐

- **확신도**: 확인. admin도 IP 전달이 필요한지는 이 분석에서 확인하지 않았습니다([security.md](security.md)의 H2가 다룹니다).
- **근거**: 같은 경로의 ts/tsx 134개 중 105개(9,626줄)가 완전히 같고 29개가 다릅니다(`cmp`). `api/shared/client.ts`는 ceo에만 클라이언트 IP·User-Agent 전달이 있습니다. web의 `lib/api.ts`도 같은 구조의 세 번째 사본입니다.
- **왜 문제인가**: 한쪽의 수정이 다른 쪽에 반영되지 않습니다. F3과 F5가 그 사례입니다.
- **개선 방향**: npm workspaces로 API 클라이언트·인증부터 공유하고, UI 컴포넌트는 그다음에 옮깁니다.

## F10. [MEDIUM] admin·ceo의 브라우저 오류가 운영에서 수집되지 않음

- **확신도**: 확인
- **근거**: `logger-browser.ts`를 import하는 곳이 두 앱 모두 0건이라 `/api/logs`로 보내는 코드가 없습니다. `error.tsx`는 `console.error`만 쓰는데, `next.config.mjs`의 `removeConsole`이 운영 빌드에서 이를 제거합니다. web은 `instrumentation-client.ts`로 연결돼 있습니다.
- **왜 문제인가**: F3 같은 화면 오류가 나도 운영에서 알 수 없습니다.
- **개선 방향**: web의 `instrumentation-client.ts` 방식을 이식합니다.

## F11. [MEDIUM] 앱 간 버전과 도구가 어긋나 있음

- **확신도**: 버전은 확인. 미사용 의존성은 문자열 검색 결과라 제거 전 재확인이 필요합니다.
- **근거** (package-lock.json)

| | web | admin·ceo |
|---|---|---|
| next | 15.5.12 | 16.2.9 |
| react | 19.1.0 | 19.2.7 |
| zod | 4.3.6 | 4.4.3 |
| lucide-react | 0.561.0 | 1.18.0 |
| 린트 | ESLint + Prettier | Biome |
| 폼 | `useState` + zod | react-hook-form |

  - web은 `eslint-config-next`(15.4.6)도 next와 맞지 않습니다.
  - src와 루트 설정에서 import가 없는 의존성: web `next-themes`, `react-custom-roulette-r19`, `react-hot-toast` / ceo `@tanstack/react-table`, `d3-geo`, `topojson-client`.
- **왜 문제인가**: F9의 공유 패키지화를 막고 업그레이드를 세 번 하게 만듭니다.
- **개선 방향**: web을 Next 16으로 올린 뒤 공유를 시작합니다.

## F12. [LOW] 접근성, 이미지, 문서의 작은 결함

- **접근성**: 이름 없는 아이콘 버튼 후보가 web 13, admin 14, ceo 4곳입니다(스크립트 대조, 오탐 가능). 예: `ShopDetailBookmarkButtonServer.tsx`, `ReviewOptionButton.tsx`.
- **이미지**: `<img>`가 admin 36, ceo 6곳이고 `noImgElement` 억제 주석이 42건입니다. 목록 썸네일도 원본을 받습니다. 내부 도구라 우선순위는 낮습니다.
- **폰트**: `frontend/web/public/font`에 약 30MB 원본 폰트가 4개(합계 약 119MB) 추적됩니다. woff2가 먼저 선언돼 사용자 영향은 작고, 저장소와 배포 용량 문제입니다.
- **ceo 테마**: 배달지역 지도와 토스트가 `next-themes`의 `useTheme`을 쓰지만 `ThemeProvider`가 없어, 앱의 테마 설정을 따르지 않을 것으로 보입니다(추정).
- **문서**: admin·ceo `CLAUDE.md`가 "mock data, no real backend"라고 적고 있으나 실제로는 각각 191개, 184개의 API 호출이 있습니다.

## 조사했지만 큰 문제가 없던 영역

- **타입 우회**: `any`와 `@ts-ignore` 계열은 세 앱 모두 0건. `as unknown as`는 web 1, admin 17건으로 대부분 폼 초기값과 데모 지도입니다.
- **TODO/FIXME**: 전체 2건(web). 하나는 F6, 하나는 예약 상세의 리뷰 링크입니다.
- **admin API 경로**: 호출 191건이 모두 backend 경로와 일치합니다.
- **조회 실패 처리**: admin 20개, ceo 13개의 API 조회 페이지가 모두 `error`를 다룹니다. 문제는 그다음 화면의 버튼(F3)입니다.
- **결제 승인·취소**: 별도 timeout이 있고, 취소는 "결과 불명" 상태를 따로 처리합니다.
- **web 데이터 패칭·캐싱**: Server Component 조회와 React Query가 나뉘어 있고, 공용 데이터에 1시간 또는 60초 재검증을 씁니다.
- **web 폼 검증**: 15개 폼 파일이 zod와 공통 `lib/form.ts`를 씁니다.
- **"use client"**: 훅·핸들러가 없는 후보가 web 27, admin 60, ceo 37개지만 UI 프리미티브와 `error.tsx`가 섞여 있어 남용으로 단정하지 않았습니다.

## 확인하지 못한 것

- 실제 번들 크기(빌드 금지), 타입체크 통과 여부, 모든 항목의 브라우저 재현
- 분석 중 `frontend/web/src/hooks/useCartInfo.ts`가 수정된 상태였습니다. 다른 세션의 변경입니다.

## 권장 순서

F1 → F2의 주문 요청사항·admin 옵션명 → F3 → F4 → F5, 그다음 F7의 CI 검사와 타입 생성으로 재발을 막습니다.
