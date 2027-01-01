# Frontend 프로젝트 리뷰

> 작성일: 2026-10-08 · 대상 커밋: `7ad87d5e7` (main) · 범위: `frontend/{web,admin,ceo}` Next.js 앱 3개
>
> 이 문서는 코드 수정 없이 세 앱을 읽고 작성한 리뷰입니다. 아키텍처(앱 간 구조·공유·경계), 비즈니스(결제·인증·주문이 사용자 입장에서 올바르게 흐르는가), 그리고 결함과 개선 제안을 담습니다. 모든 항목은 2차 검증에서 실제 코드와 다시 대조했습니다(문서 끝 "검증 결과"). 개발 서버 기동이나 브라우저 조작은 하지 않았습니다.

---

## 1. 한 줄 요약

**토큰 저장·API 클라이언트·에러 정규화 같은 기반은 잘 설계돼 있지만, 결제 플로우의 실패 경로와 인증 쿠키·리다이렉트 처리에 사용자가 직접 겪을 결함이 있습니다.** 또한 admin·ceo 두 앱이 거의 같은 코드를 각자 들고 있어 한쪽만 고쳐지는 드리프트가 이미 발생했습니다.

| 축 | 판정 | 근거 |
|---|---|---|
| 아키텍처 | **보통** | 계층 규칙(page→_components→domains)은 잘 지켜짐. 그러나 3앱 간 공유 계층이 없어 ApiClient·인증 헬퍼가 복제·드리프트 |
| 비즈니스 플로우 | **조치 필요** | 결제 실패 콜백 404, 결제 중복 제출, 토큰 갱신 쿠키 보안 플래그 누락, open redirect |
| 타입 안전 | **양호** | `any`는 web 1 / admin 0 / ceo 0. DTO 3건을 Java Response와 대조해 일치 |
| 테스트 | **공백** | web e2e는 존재하지 않는 경로를 참조해 사실상 죽은 자산, admin·ceo는 spec 0개 |

---

## 2. 아키텍처 리뷰

### 2.1 잘 된 점

- **라우팅 계층 규칙이 문서(`frontend/web/src/app/CLAUDE.md`)대로 지켜집니다.** `page.tsx`는 파싱·위임만, 데이터 페칭은 `*Server.tsx`(repository 직접 호출) 또는 `*Fetcher.tsx`(domain hook), 상호작용은 `*Client.tsx`로 분리돼 있습니다. `params`/`searchParams`의 `Promise` 처리도 일관됩니다.
- **토큰은 localStorage에 없습니다.** 3앱 모두 로그인 쿠키가 httpOnly이고, localStorage는 테마·배송지역 draft 같은 편의 값에만 쓰입니다.
- **ApiResponse 처리가 정규화돼 있습니다.** 3앱 클라이언트 모두 non-2xx와 `success:false`를 `errorCode`·`message`를 보존해 같은 형태로 돌려주고, 401 `redirect()`는 try/catch 바깥에서 호출됩니다. 비멱등 요청에 자동 재시도도 없습니다.
- **로그아웃은 backend 실패와 무관하게 쿠키를 지웁니다.** 서버 장애 시 사용자가 로그아웃하지 못하는 상태가 없습니다.
- **DTO가 backend 계약과 맞습니다.** web `PaymentResponse`(backend 필드의 부분집합), ceo `ShopReviewListItemResponse`(`replyable` 포함 전 필드), admin `NoticeListItemResponse`·`NoticeDetailResponse`를 Java record와 대조해 일치했습니다. backend `Boolean hidden`(nullable)이 TS에서 `boolean`인 것만 경미한 차이입니다.

### 2.2 앱 간 중복과 드리프트

| 파일 | admin | ceo | web | 상태 |
|---|---|---|---|---|
| `src/api/shared/client.ts` | 259줄 | 311줄 | `lib/api.ts` 동일 계통 | **드리프트** — XFF 전달이 ceo에만 있어 admin 접속기록은 Next 서버 IP로 남음 |
| `cookie.client.ts` | 동일 | 동일 | — | 완전 복제 |
| `server-actions.ts` | 동일 | 동일 | — | 완전 복제 |
| `refreshAction` | 있음(maxAge 7일 고정) | 있음(rememberMe 반영) | — | **드리프트** — admin은 ceo가 고친 rememberMe 결함이 그대로 남아 있고, 어느 앱에서도 호출되지 않는 죽은 코드 |
| `proxy.ts` / `middleware.ts` | 쿠키 존재만 확인 | 갱신 수행 | 갱신 수행 | **드리프트** — admin에는 refresh 경로가 없어 access 만료 시 바로 로그인 화면 |

"복제했다가 한쪽만 고친다"가 이미 세 번 일어났습니다. 모노레포 안에서 `packages/shared-auth`·`packages/api-client` 같은 공유 패키지(npm workspaces)로 묶거나, 최소한 세 파일(`client.ts`·`cookie.client.ts`·`server-actions.ts`)만이라도 한 곳에 두는 것을 권합니다.

### 2.3 경로 보호 전략이 앱마다 다릅니다

- **web** `middleware.ts`는 토큰 갱신만 하고 경로 보호는 하지 않습니다. 보호는 각 `page.tsx`가 `getIsLoggedIn()` + `redirect()`로 맡습니다. 페이지 하나가 이 호출을 빠뜨려도 걸러 줄 장치가 없습니다.
- **admin** `proxy.ts`는 쿠키 유무만 봅니다.
- **ceo** `proxy.ts`는 갱신까지 합니다.

보호가 필요한 라우트 목록을 middleware/proxy 한 곳에 두고 페이지 단위 체크는 보강용으로 남기는 것이 누락에 강합니다.

### 2.4 환경 변수 노출

- `web/src/lib/kakaoLocal.ts`가 `NEXT_PUBLIC_KAKAO_REST_API_KEY`를 `KakaoAK` 헤더에 씁니다. 다만 이 키는 카카오 로그인(`socialLoginHandlers.ts`의 authorize URL `client_id`)에도 쓰여 **어차피 브라우저에 노출되는 값**이므로, 로컬 API만 서버로 프록시해도 키를 숨길 수 없습니다. 실제 조치는 카카오 개발자 콘솔의 허용 도메인 제한을 확인하는 것이고, 키 재사용으로 쿼터를 남용당할 여지가 있다는 정도로 위험도는 낮습니다(Low).
- `web/src/hooks/useTossPayments.ts`가 `NEXT_PUBLIC_TOSSPAY_CUSTOMER_KEY` 상수 하나를 전 사용자 공용 `customerKey`로 씁니다. 토스의 고객 단위 기능(간편결제·카드 저장)이 사용자 간에 섞입니다. 회원 ID 기반 키로 바꿔야 합니다.

### 2.5 테스트 자산

- `web/e2e/page-objects/LoginPage.ts`와 `fixtures/auth.setup.ts`가 `/login`으로 이동하는데 실제 경로는 `/auth/login`이고 `/login` route는 없습니다. setup이 실패하면 인증이 필요한 스펙이 전부 막힙니다. 마지막 수정은 2026-08-07로, 라우트가 바뀐 뒤 갱신되지 않았습니다.
- admin·ceo는 `playwright.config.ts`가 `./e2e`를 가리키지만 그 디렉터리가 없습니다(spec 0개).

---

## 3. 비즈니스 관점 리뷰

### 3.1 결제 플로우 (High 2 · Medium 2)

**[H-1] 결제 실패 콜백이 404로 떨어집니다.**
- 위치: `web/src/app/places/[id]/order/[orderMethod]/checkout/_components/ShopOrderCheckoutContentClient.tsx` `handlePayment`가 `failUrl: /api/payments/tosspayments/fail`을 넘깁니다. 그런데 `src/app/api/payments/tosspayments/`에는 `success/route.ts`만 있습니다.
- 사용자 영향: 카드 거절·한도 초과·사용자 취소가 나면 토스가 이 경로로 리다이렉트하고 **404 화면**이 뜹니다. 주문·결제는 PENDING으로 남아 포인트·쿠폰이 묶입니다(backend 리뷰의 "FAILED 후 재결제 불가"와 맞물려 이 주문은 복구 경로가 없습니다).
- 조치: `fail/route.ts`를 만들어 `code`·`message`를 받아 `/payments/fail`로 보내거나, `failUrl`을 바로 `/payments/fail`로 지정합니다. success route는 이미 필수 파라미터 누락 시 `/payments/fail`로 보내고 있어 그 페이지는 존재합니다.

**[H-2] 결제 버튼 중복 제출 방지가 없습니다.**
- 위치: 같은 파일 `handlePayment`와 `PaymentActionBar.tsx`. 버튼에 `disabled`/pending 처리가 없고 `useState`에 제출 중 상태도 없습니다.
- 사용자 영향: 더블클릭하면 `createOrder → createPayment`가 두 번 실행돼 **주문이 2건** 생깁니다(멱등키 없음). `await tossPayment.requestPayment`에 try/catch가 없어 SDK가 reject하면 처리되지 않은 rejection이 됩니다.
- 조치: `isSubmitting` 상태로 버튼을 잠그고 핸들러 진입 시 early return, `requestPayment`를 try/catch로 감싸 토스트 처리.

**[M-1] 약관·개인정보 HTML을 sanitize 없이 렌더합니다** — `web/src/components/ui/HtmlContent.tsx`(약관·개인정보 페이지), 그리고 약관 다이얼로그를 띄우는 `AuthSignupContent.tsx`·`AuthSignupSocialForm.tsx`·`CupDepositPolicyLink.tsx`·`ReservationContentClient.tsx` 5곳의 `dangerouslySetInnerHTML`. 모두 관리자가 작성한 정책 HTML을 그대로 넣습니다. (admin·ceo의 `chart.tsx`·`theme-boot.tsx`는 정적 스타일·스크립트라 대상이 아닙니다.) 관리자 계정이 탈취되면 저장형 XSS가 됩니다. DOMPurify 적용을 권합니다.

**[M-2] Toss `customerKey` 공용** — 2.4 참조.

### 3.2 인증 플로우 (High 2 · Medium 2)

**[H-3] ceo 토큰 갱신 후 httpOnly·secure가 빠집니다.**
- 위치: `frontend/ceo/src/proxy.ts:68-70`. `res.cookies.set(ACCESS_TOKEN/REFRESH_TOKEN/REMEMBER_ME, …, { path: "/", maxAge })`만 지정합니다.
- 로그인 때(`feature/auth/actions.ts` `persistSession`)는 `{ maxAge, httpOnly: true }`인데, 한 번 갱신되면 JS가 읽을 수 있는 쿠키로 바뀝니다. XSS 한 번으로 refreshToken까지 탈취됩니다.
- 조치: web `middleware.ts`의 갱신 쿠키가 이미 올바른 기준입니다(`httpOnly: true`, `secure: production`, `sameSite: 'lax'`). ceo의 proxy와 `persistSession` 둘 다 이 옵션으로 맞추고, 쿠키 옵션을 한 상수로 두어 공유합니다.

**[H-4] admin·ceo 로그인 후 open redirect.**
- 위치: `frontend/{admin,ceo}/src/app/(main)/auth/_components/login-form.tsx:37-38`이 `searchParams.get("callbackUrl")`을 검증 없이 `router.push`합니다.
- 공격: `/auth/login?callbackUrl=https://evil.com` 링크로 로그인한 점주·관리자가 피싱 페이지로 이동합니다. 관리자 계정이 대상이라 위험도가 높습니다.
- 조치: `/`로 시작하고 `//`로 시작하지 않는 값만 허용하고, 그 외는 기본 경로로 보냅니다.

**[M-3] refresh 동시 실행 경합** — `web/src/middleware.ts`, `ceo/src/proxy.ts`. backend `MemberTokenService.refresh`는 refresh 토큰을 새로 저장해 덮어씁니다(rotation). 만료 직후 RSC·prefetch 요청이 동시에 오면 두 번째 갱신이 실패하고 쿠키가 삭제돼 **강제 로그아웃**됩니다. 갱신 결과를 짧게 캐시하거나 backend가 직전 토큰을 grace period 동안 허용해야 합니다.

**[M-4] admin에 refresh 경로가 없습니다** — 2.2 참조. access 토큰이 만료되면 401을 받고 곧바로 로그인 화면으로 갑니다. 관리자 작업 중 입력 내용이 유실됩니다.

**[M-5] X-Forwarded-For 위조** — `ceo/src/api/shared/client.ts` `getForwardedClientHeaders`는 클라이언트가 보낸 XFF를 그대로 전달합니다. 주석은 "이번 홉을 잇는다"고 하지만 코드는 잇지 않습니다. backend가 첫 값을 채택하므로 접속기록이 위조되고 IP 기준 로그인 rate limit도 우회됩니다. backend 리뷰 M-10과 같은 뿌리입니다.

### 3.3 폼·검증

- **[L-1]** backend `NoticeCreateRequest`에 `@Size`가 없습니다. 프론트 zod(200/1000)는 DB `VARCHAR(200/1000)`과 맞지만, API를 직접 호출하면 DB 예외로 500이 납니다. 검증은 프론트가 아니라 backend에도 있어야 합니다.
- **[L-2]** `as` 캐스트 수(정규식 기준 근사치): web 약 60 / admin 약 120 / ceo 약 30. admin이 많은 것은 테이블 컬럼·폼 타입 변환이 몰려 있기 때문으로 보이며, 메모리에 기록된 "docs/tasks 스펙과 실제 backend 계약 드리프트"를 가리는 통로가 될 수 있습니다. 샘플 3건은 일치했지만 전수는 보지 않았습니다.

### 3.4 문제 없음으로 확인한 영역

토큰 저장 방식(localStorage 미사용·httpOnly 로그인 쿠키), 로그아웃 처리, ApiResponse 정규화·401 처리, 자동 재시도 없음, 결제 금액 검증(success route가 금액 정수 검증, 서버가 pgOrderId 기준 재검증), `any` 사용 거의 없음, DTO 3건 일치.

미확인: `lsp_diagnostics` 전수, `useEffect` 의존성·언마운트 후 setState 전수, Next 16에서 middleware가 심은 쿠키가 같은 요청의 `cookies()`에 반영되는지(갱신 직후 첫 RSC 요청이 401이 되는지).

---

## 4. 개선 제안 (우선순위)

### P0 — 즉시
1. **결제 fail route 추가** (H-1). 한 파일 추가로 끝나며 사용자가 404를 보는 경로를 막습니다.
2. **결제 버튼 pending 잠금 + requestPayment try/catch** (H-2).
3. **ceo proxy 갱신 쿠키에 httpOnly/secure/sameSite** (H-3). 쿠키 옵션 상수를 `persistSession`과 공유.
4. **admin·ceo callbackUrl 검증** (H-4). 상대 경로만 허용하는 헬퍼 하나를 두 앱이 공유.

### P1 — 다음 스프린트
5. **admin에 refresh 경로 추가 또는 죽은 `refreshAction` 제거** (M-4). ceo proxy를 기준으로 통일.
6. **Toss customerKey를 회원 ID 기반으로** (M-2), **카카오 콘솔 허용 도메인 제한 확인** (2.4).
7. **`dangerouslySetInnerHTML` 4곳에 DOMPurify** (M-1).
8. **refresh 경합 완화** (M-3) — backend와 함께 grace period 설계.
9. **XFF 전달 제거 또는 올바른 append** (M-5) — backend 신뢰 프록시 설정과 한 벌로.

### P2 — 구조
10. **공유 패키지 도입**: `client.ts`·`cookie.client.ts`·`server-actions.ts`·쿠키 옵션·callbackUrl 검증을 `packages/`로 이동. 2.2의 드리프트 세 건이 재발하지 않게 하는 유일한 방법입니다.
11. **경로 보호를 middleware/proxy 한 곳으로** (2.3). 보호 라우트 목록을 상수로 두고 페이지 체크는 보강용.
12. **web e2e 복구 또는 삭제** (2.5). `/login` → `/auth/login` 수정 후 setup이 통과하는지 확인하고, 유지하지 않을 자산이면 `playwright.config.ts`와 함께 제거. admin·ceo는 `./e2e` 참조를 지우거나 최소 스모크 spec 1개를 둡니다.
13. **backend Request에 `@Size` 등 제약 보강** (L-1) — 프론트 zod 스키마와 1:1로 맞추는 작업을 플랜으로.

---

## 5. 피드백 (설계 관점)

- **"성공 경로는 꼼꼼하고 실패 경로는 비어 있다"가 결제 플로우의 패턴입니다.** success route는 금액 정수 검증·필수 파라미터 검증·fail 페이지 폴백까지 갖췄는데, 정작 토스가 호출하는 fail route는 없습니다. 외부 콜백은 성공·실패 두 URL을 항상 쌍으로 만들고, 플랜의 e2e 시나리오(`docs/tasks/playwright.md`)에 "카드 거절" 케이스를 기본 항목으로 넣는 것을 권합니다.
- **인증 코드가 세 벌이라 보안 수정이 세 번 필요합니다.** ceo가 rememberMe를 고쳤을 때 admin은 그대로였고, ceo가 XFF를 추가했을 때 admin은 추가되지 않았으며, ceo proxy의 쿠키 옵션은 로그인 액션과 갈라졌습니다. 세 건 모두 "같은 코드가 두 곳에 있어서" 생긴 일입니다. 공유 패키지는 리팩터링이 아니라 보안 조치로 보는 것이 맞습니다.
- **`NEXT_PUBLIC_` 접두사는 "공개해도 되는 값"의 선언입니다.** 결제 고객 키가 전 사용자 공용 상수로 그 자리에 있는 것은 "공개 여부"와 "사용자별 값인가"를 함께 따지지 않았다는 신호입니다. 환경변수 추가 시 체크리스트("브라우저에 보여도 되는가, 사용자마다 달라야 하는가")를 두는 것을 권합니다.
- **e2e 자산은 있거나 없거나 둘 중 하나여야 합니다.** 깨진 채 남아 있는 테스트는 "테스트가 있다"는 착각을 주고, 실제로는 아무것도 보호하지 않습니다. 이 저장소는 브라우저 검증을 별도 세션(MCP Playwright)이 맡는 운영 규칙이 있으므로, `@playwright/test` 스펙을 유지할지 결정하고 그에 맞게 정리하는 것이 먼저입니다.

---

## 부록 — 검증 방법

- 3개 앱의 middleware/proxy, ApiClient, 인증 액션, 토스 결제 경로를 읽고, 위험 패턴(`dangerouslySetInnerHTML`·`NEXT_PUBLIC_`·`any`·`as`·localStorage)을 grep으로 전수 확인했습니다. DTO 3건은 대응 Java Response record와 필드 단위로 대조했습니다.
- High 4건(fail route 부재·중복 제출 가드 부재·ceo 쿠키 옵션·open redirect)은 해당 파일을 직접 열어 재확인했습니다.
- `npm run build`·개발 서버 기동·브라우저 조작은 하지 않았습니다. 브라우저 검증은 별도 세션 대상입니다.

---

## 검증 결과 (2차 대조, 2026-10-08)

1차 리뷰의 모든 주장을 실제 코드와 다시 대조했습니다. High 4건은 그대로이며, 아래 항목을 정정했습니다.

| 항목 | 1차 서술 | 실제 코드 | 조치 |
|---|---|---|---|
| `dangerouslySetInnerHTML` | web 4곳 | web 5곳(`AuthSignupContent.tsx` 누락). admin·ceo의 `chart.tsx`·`theme-boot.tsx`는 정적이라 무관 | 정정 |
| Kakao REST 키 노출 | Medium, 서버 프록시 권고 | 같은 키가 카카오 로그인 `client_id`로 원래 브라우저에 노출됨. 프록시로 숨길 수 없음 | Low로 낮추고 권고 변경 |
| ceo 갱신 쿠키 조치 | `persistSession`과 같은 옵션(httpOnly·secure·sameSite) | `persistSession`은 httpOnly만 있음. 올바른 기준은 web `middleware.ts` | 기준 정정 |
| `as` 캐스트 | 74 / 120 / 34 | 정규식에 따라 약 60 / 120 / 30 | 근사치로 표기 |

**그대로 확인된 항목**: H-1(`tosspayments/`에 `success/route.ts`만 존재), H-2(`PaymentActionBar`에 disabled 없음, `handlePayment`에 제출 상태·`requestPayment` try/catch 없음), H-3(ceo `proxy.ts:68-70`에 maxAge·path만), H-4(admin·ceo `login-form.tsx:37-38` 검증 없는 `router.push`), M-2(Toss customerKey 공용 상수), M-3(backend refresh가 저장 토큰을 덮어써 동시 갱신 시 한쪽 실패), M-4(admin proxy는 쿠키 유무만 확인, `refreshAction`은 두 앱 모두 호출처 0, admin 쿠키 기본 maxAge 7일), M-5(ceo가 클라이언트 XFF를 그대로 전달), `client.ts` 259/311줄, `cookie.client.ts`·`server-actions.ts` admin·ceo 완전 동일, web e2e `/login` 참조(실제 경로 `/auth/login`, 마지막 수정 2026-08-07), admin·ceo `./e2e` 디렉터리 없음, backend `NoticeCreateRequest`에 `@Size` 없음, `any` 1/0/0, web에서 `getIsLoggedIn()`으로 보호하는 페이지 32곳.
