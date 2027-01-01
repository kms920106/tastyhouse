# 프로젝트 개선점 분석 — 종합 (2027-01-01)

tastyhouse 저장소 전체를 backend 설계, frontend, 보안, 테스트·CI·운영 네 영역으로 나눠 분석한 결과입니다. 이 문서는 우선순위 요약이고, 근거와 수정 방향은 영역별 문서에 있습니다.

| 문서 | 내용 |
|---|---|
| [backend.md](backend.md) | 주문·결제·회원의 로직 결함, 성능, DB 제약, 구조 부채 (B1~B12) |
| [frontend.md](frontend.md) | API 계약 불일치, 세션, 오류 화면, 중복 코드 (F1~F12) |
| [security.md](security.md) | 인증·인가, rate limit, 세션, 로깅 (H1~H2, M1~M9, L1~L8) |
| [ops.md](ops.md) | CI, 스키마 이력, 배포, 관측성, 테스트 분포, 문서 비용 (O1~O12) |

## 분석 조건

- 기준: 2027-01-01 작업 트리(미커밋 변경 포함).
- 방법: 읽기 전용 정적 분석. 빌드, 테스트, 서버 기동, 실호출, 브라우저 조작, DB 조회, 의존성 감사(`npm audit` 등)는 하지 않았습니다.
- 확신도 표기
  - **재확인**: 에이전트 보고를 주 세션이 코드로 다시 확인한 항목
  - **확인**: 분석 에이전트가 파일을 열어 확인한 항목(주 세션 재확인 없음)
  - **추정**: 코드 근거는 있으나 동작을 재현하지 않은 항목
- 같은 작업 트리를 다른 세션이 함께 쓰고 있습니다. `OrderProductValidationService.java`와 `frontend/web/src/hooks/useCartInfo.ts`는 분석 시점에 미커밋 수정 상태였습니다.

## 1순위: 바로 고칠 결함

| # | 문제 | 영향 | 확신도 | 상세 |
|---|---|---|---|---|
| 1 | 주문 접수가 상품의 가게 소속을 검사하지 않음 | A가게 `shopId`에 B가게 `productId`를 넣은 주문이 접수될 수 있음. 최소주문금액·배달팁은 A 기준, 가격은 B 기준 | 재확인(HTTP 재현 없음) | backend B1 |
| 2 | 소셜 가입이 휴대폰 인증·중복 검사를 하지 않음 | 기존 회원 번호로 가입하면 그 회원의 휴대폰 로그인이 깨짐. 미가입자 번호를 선점하면 번호 주인이 나중에 공격자가 만든 계정으로 로그인됨 | 재확인(인증 토큰 필드 부재까지) | backend B2, security H1 |
| 3 | web 가입·인증 API 경로와 필드명이 backend와 다름 | 신규 가입, 휴대폰 로그인, 소셜 연동, 번호 변경이 막힘 | 재확인(경로 불일치까지) | frontend F1 |
| 4 | web·admin의 IP 기준 rate limit이 전 사용자 공용 버킷 | 누군가 분당 10회 실패하면 모든 회원 로그인이 429가 될 수 있음 | 재확인(영향 범위는 배포 구성에 따라 다름) | security H2 |

## 2순위: 결제·세션·운영의 빈틈

| 문제 | 확신도 | 상세 |
|---|---|---|
| 결제 버튼 중복 클릭 방지 없음, web API 기본 timeout 3초 | 재확인(timeout), 중복 주문 발생은 추정 | frontend F4 |
| 주문 요청사항(`request`)을 backend가 받지 않아 유실 | 확인 | frontend F2 |
| 환불 요청이 접수만 되고 처리 경로가 없음 | 확인 | backend B3 |
| 결제 취소 자동 대사 없음, graceful shutdown 미설정 | 재확인(설정 부재), 종료 시나리오는 추정 | backend B4, ops O4 |
| 비밀번호 변경 후 기존 세션 유지 | 확인 | security M2 |
| 소셜 로그인 콜백이 `state`를 검증하지 않음 | 재확인 | security M3 |
| 업로드 파일 ID에 소유자가 없어 남의 파일 URL 획득 가능 | 확인(파일 열람은 추정) | security M1 |
| admin·ceo 세션 갱신 미동작, ceo 갱신 쿠키에 HttpOnly 없음 | 재확인(쿠키 속성) | frontend F5, security L1 |
| admin·ceo `error.tsx` 27개의 "다시 시도" 버튼 미동작 | 확인(클릭 재현 없음) | frontend F3 |
| 커넥션 풀 5 + 트랜잭션 안 외부 호출 + SMTP 타임아웃 없음 | 확인(풀 고갈은 추정) | backend B6 |
| 배치 13개가 스레드 1개 공유, 실패 신호는 ERROR 로그뿐 | 확인 | backend B9, ops O5 |

## 3순위: 재발을 막는 구조 개선

| 문제 | 상세 |
|---|---|
| frontend에 작동하는 자동 검사(lint·typecheck·테스트·빌드)가 없음 | ops O1, frontend F7 |
| backend 응답 타입 약 600개를 손으로 옮겨 관리 | frontend F2 |
| 스키마 변경 절차(ALTER·백필·순서)가 커밋되지 않음 | ops O2, backend B10 |
| "1건만" 규칙이 UNIQUE 없이 조회 후 저장으로만 지켜짐, 주요 조회 컬럼 인덱스 부재 | backend B5, B7 |
| 배포·실행 환경 정의와 관측 수단이 저장소에 없음 | ops O3, O4 |
| Spring Boot 3.2.4 고정, 의존성 갱신 자동화 없음 | ops O7, security M6 |
| admin·ceo 복제와 템플릿 데모 코드 잔존 | frontend F8, F9 |
| 규칙 문서 분량과 문서 유지 커밋의 비용, 깨진 링크·낡은 수치 | ops O9, O10, backend B11 |

## 문제없던 영역

- PG 승인 흐름: 트랜잭션 밖 호출, 멱등키, 금액 재대조, 승인 대사가 갖춰져 있습니다.
- 쿠폰·포인트 경합은 모두 `FOR UPDATE`를 거치고, 주문 금액은 서버가 재계산해 대조합니다.
- 점주·회원 IDOR는 추적한 경로에서 모두 막혀 있었습니다(업로드 파일 ID 제외).
- `SensitiveFieldMasker` 미배선은 고쳐졌습니다. 비밀번호·토큰은 마스킹됩니다(개인정보 필드는 security M8 참조).
- 추적 파일의 실제 시크릿, MyBatis `${}`, frontend의 `any`·`@ts-ignore`, backend `@Disabled`는 모두 0건입니다.
- backend CI는 전 모듈 단위 테스트, ArchUnit 가드, 통합 테스트 6종을 돌립니다.

## 확인하지 못한 것

- 모든 항목의 실호출·브라우저 재현
- 운영 DB의 실제 제약·인덱스·스키마 적용 상태
- 운영 배포 방식, 로그 수집·알림 구성, WAF 등 앞단 방어
- GitHub Actions 실행 이력·소요 시간
- 의존성의 개별 CVE 해당 여부
- 0원 주문(쿠폰·포인트 전액)의 온라인 결제 처리, 리뷰 삭제 시 좋아요·댓글·답글 행 잔존 여부
- 내 정보의 휴대폰 번호 변경이 토큰 subject 불일치로 항상 실패한다는 의심(security 부수 발견)

## 권장 착수 순서

1. 1순위 1 → 2 → 3 → 4. 1·2번은 돈·권한 경로라 통합 테스트 추가가 함께 필요합니다. 2·3번은 backend와 frontend를 같이 바꿔야 합니다.
2. 수정이 작은 것: SMTP 타임아웃, `server.shutdown: graceful`, ceo 갱신 쿠키 속성, 로그인 후 `callbackUrl` 검증, Next 보안 헤더, 가게 사진 조회 조건.
3. CI에 frontend lint + `tsc --noEmit` 추가, 적용한 DDL을 커밋되는 폴더로 이동.
4. DDL·데이터 점검이 필요한 것: UNIQUE 제약, 인덱스, 취소 대사 배치.
5. 계획이 필요한 것: 환불 처리, Flyway, Spring Boot 업그레이드, admin·ceo 공유 패키지, 문서 분할.
