> AI 규칙(한국어 답변·빌드 미실행·체크리스트 질문), GIT 규칙(`NO_COMMIT_OR_ROLLBACK`·추천 커밋 메시지), 플랜 작성 규칙, 일반 네이밍 규칙 등 리포 전체 공통 규칙은 **리포지토리 루트의 `CLAUDE.md`** 를 참조합니다. 이 파일은 backend 고유 컨벤션만 다룹니다.

규칙을 바꿀 때는 본문을 현재 규칙으로 덮어쓰고, 결정 경위는 그 규칙을 소유한 `AGENTS.md`의 `## 결정 경위` 절에 남긴다(루트 `CLAUDE.md`의 "규칙 문서 개정 규칙" 절).

## 이 파일의 역할 (색인)

이 파일은 backend 작업 때 **자동으로 읽히는 색인**입니다. 규칙의 상세판은 [`docs/conventions/`](docs/conventions/) 아래 주제별 문서 7개에 있고, 자동으로 읽히지 않습니다. 그래서 다음을 지킵니다.

- **작업을 시작하기 전에 아래 "작업별로 먼저 읽을 문서" 표에서 해당 문서를 직접 엽니다.** 이 파일의 요약만 보고 판단하지 않습니다.
- 가드 테스트(ArchUnit·컨벤션 테스트)가 실패하면, 실패 메시지가 가리키는 규칙을 아래 "절 색인"에서 찾아 그 문서를 읽고 고칩니다. 대개 코드가 아니라 규약을 어긴 것입니다.
- 규칙을 바꿀 때는 그 규칙이 사는 `docs/conventions/*.md`를 고칩니다. 이 파일에는 상세 내용을 다시 쓰지 않습니다(두 벌로 갈라지기 때문입니다).
- 새 규칙 절을 추가하면 해당 주제 문서에 쓰고, 아래 "절 색인"에 한 줄을 추가합니다.

## 작업별로 먼저 읽을 문서

| 하려는 작업 | 먼저 읽을 문서 |
|---|---|
| 모듈 추가·의존성 변경, 빈 등록·스캔, 앱 간 코드 공유 위치 판단, 설정 클래스 | [`modules.md`](docs/conventions/modules.md) |
| 유스케이스·서비스 추가, 포트(`*Port`)·어댑터 추가·분할, 조회 계약(query DAO·Result) 추가 | [`ports-cqrs.md`](docs/conventions/ports-cqrs.md) |
| 도메인 모델·VO·enum 추가, 컨텍스트 간 호출, 이벤트 리스너 | [`domain-model.md`](docs/conventions/domain-model.md) |
| JPA 엔티티·매퍼, QueryDSL 쿼리, 락·재시도 | [`persistence.md`](docs/conventions/persistence.md) |
| 컨트롤러, Request/Response record, 페이징·파일 URL·등록 응답 | [`api-layer.md`](docs/conventions/api-layer.md) |
| 에러코드 추가, 예외 던지기·번역 | [`errors.md`](docs/conventions/errors.md) |
| 모든 java 코드 작성 (import 순서·빈 줄·접근 제어자·주석·record·네이밍) | [`code-style.md`](docs/conventions/code-style.md) |

## 항상 지키는 핵심 규칙

아래는 위반이 잦고 대부분 가드 테스트로 빌드가 깨지는 규칙입니다. 한 줄 요약이므로 작업 전에는 링크한 절을 읽습니다.

- **java 파일에는 주석을 쓰지 않습니다.** 설계 근거는 `AGENTS.md`·`docs/domain`이 소유합니다. 잔존 주석 검사의 기대값은 0이 아니라 `1`입니다 → [java 주석 금지 규칙](docs/conventions/code-style.md#java-주석-금지-규칙-설계-근거는-agentsmddocsdomain이-소유한다)
- **내부 구현은 package-private**으로 둡니다 → [접근 제어자 규칙](docs/conventions/code-style.md#접근-제어자-규칙-내부-구현은-package-private)
- **import 순서**는 `ImportOrderConventionTest`가 강제합니다 → [코딩 스타일 (import 순서)](docs/conventions/code-style.md#코딩-스타일-import-순서)
- **에러코드는 그것을 던지는 가장 안쪽 모듈의 카탈로그가 소유**합니다 → [예외·에러코드 소유 규칙](docs/conventions/errors.md#예외에러코드-소유-규칙-errorcodespec-공통-계약--businessexception-단일-계층)
- **앱 소속은 Gradle 모듈이 표현**합니다. 다른 앱 모듈의 타입은 쓸 수 없습니다 → [앱 모듈 경계 규칙](docs/conventions/modules.md#앱-모듈-경계-규칙-앱-마커-제거--앱-소속은-gradle-모듈이-표현한다)
- **api 모듈은 QueryDSL·infrastructure를 쓰지 않습니다** → [api 모듈 QueryDSL·infra 전면 금지 규칙](docs/conventions/api-layer.md#api-모듈-querydslinfra-전면-금지-규칙-archunit-강제--챕터-04로-완료)
- **`JpaRepository`에 메서드를 선언하지 않습니다.** 조건 있는 조회는 QueryDSL 어댑터가 소유합니다 → [JpaRepository 메서드 선언 금지 규칙](docs/conventions/persistence.md#jparepository-메서드-선언-금지-규칙-조건-있는-조회는-querydsl-어댑터가-소유)
- **엔티티의 enum 컬럼은 `String` 필드 + `@Column(columnDefinition = "VARCHAR(n)")`** 입니다 → [enum ↔ DB 컬럼 매핑 규칙](docs/conventions/persistence.md#enum--db-컬럼-매핑-규칙-엔티티-enum-컬럼은-string-필드--columncolumndefinition--varcharn)
- **읽고 판정한 뒤 덮어쓰는 값(잔액·사용 여부·상태)과 그 행을 저장하는 경로는 `find…ForUpdate` 잠금 조회로 읽습니다**(`ContendedStateLockRulesTest`가 강제. 잠금 조회 없이 읽고 저장하는 애그리거트는 이유를 분류해야 빌드가 통과) → [경합 값 쓰기 규칙](docs/conventions/persistence.md#경합-값-쓰기-규칙-읽고-판정한-뒤-쓰는-값은-잠금조건부-updateversion-중-하나를-거친다)
- **반드시 있어야 하는 조회는 서비스 본문에서 포트 `find…`에 `orElseThrow(() -> new ResourceNotFoundException(…))`를 붙입니다.** 같은 조회는 같은 코드로 번역하고(`*LoadPort` 조회는 `RequiredLookupTranslationConventionTest`가 강제), 포트 조회를 감싸 404만 던지는 private 헬퍼를 두지 않습니다 → [필수 조회 규칙](docs/conventions/ports-cqrs.md#필수-조회-규칙-서비스가-포트-find의-빈-optional을-404로-번역한다)
- **등록(POST) API는 생성된 `Long` id만 반환**합니다 → [등록(POST) API 응답 본문 규칙](docs/conventions/api-layer.md#등록post-api-응답-본문-규칙-생성된-long-id만-반환)

## 절 색인

제목은 다른 문서·테스트 메시지가 참조하므로 상세 문서에서도 원래 제목 그대로 둡니다.

### [modules.md](docs/conventions/modules.md) — 모듈 구조·등록·경계

- [모듈 지도 (모듈 재편 완료 + application 모듈 통합 + external 분리 + 앱 모듈 재분리)](docs/conventions/modules.md#모듈-지도-모듈-재편-완료--application-모듈-통합--external-분리--앱-모듈-재분리)
- [모듈 등록 컨벤션 (auto-configuration — 챕터 02)](docs/conventions/modules.md#모듈-등록-컨벤션-auto-configuration--챕터-02)
- [패키지 최상위 지도](docs/conventions/modules.md#패키지-최상위-지도)
- [infrastructure 패키지 규칙 (루트 = 모듈명)](docs/conventions/modules.md#infrastructure-패키지-규칙-루트--모듈명)
- [앱 모듈 경계 규칙 (앱 마커 제거 — 앱 소속은 Gradle 모듈이 표현한다)](docs/conventions/modules.md#앱-모듈-경계-규칙-앱-마커-제거--앱-소속은-gradle-모듈이-표현한다)
- [앱 마커 규칙 (챕터 03 — 스캔이 패키지에서 애노테이션으로)](docs/conventions/modules.md#앱-마커-규칙-챕터-03--스캔이-패키지에서-애노테이션으로)
- [api 모듈 공용 플럼빙 소유 규칙 (`api-common-module`)](docs/conventions/modules.md#api-모듈-공용-플럼빙-소유-규칙-api-common-module)
- [infrastructure-module 계층 방향 규칙 (ArchUnit — `LayerRulesTest`)](docs/conventions/modules.md#infrastructure-module-계층-방향-규칙-archunit--layerrulestest)
- [모듈 경계 규칙 (계층 × 앱 2차원 + 기술별 infrastructure)](docs/conventions/modules.md#모듈-경계-규칙-계층--앱-2차원--기술별-infrastructure)
- [컴포지션 루트 규칙 (조립은 실행 앱 모듈의 것 — 챕터 03)](docs/conventions/modules.md#컴포지션-루트-규칙-조립은-실행-앱-모듈의-것--챕터-03)
- [시크릿 파일 로딩 규칙 (configtree — 경로 주입 금지, 내용 주입)](docs/conventions/modules.md#시크릿-파일-로딩-규칙-configtree--경로-주입-금지-내용-주입)

### [ports-cqrs.md](docs/conventions/ports-cqrs.md) — 포트·CQRS·유스케이스

- [아웃바운드 포트·어댑터 네이밍 규칙 (`LoadPort`·`SavePort` ↔ `PersistenceAdapter`, `QueryPort` ↔ `QueryAdapter`)](docs/conventions/ports-cqrs.md#아웃바운드-포트어댑터-네이밍-규칙-loadportsaveport--persistenceadapter-queryport--queryadapter)
- [필수 조회 규칙 (서비스가 포트 `find…`의 빈 `Optional`을 404로 번역한다)](docs/conventions/ports-cqrs.md#필수-조회-규칙-서비스가-포트-find의-빈-optional을-404로-번역한다)
- [영속 포트 기술 중립 규칙 (포트는 JPA·MyBatis 어느 쪽으로도 구현될 수 있어야 한다)](docs/conventions/ports-cqrs.md#영속-포트-기술-중립-규칙-포트는-jpamybatis-어느-쪽으로도-구현될-수-있어야-한다)
- [소셜 로그인 SPI 규칙 (`application`의 `auth.port.out`)](docs/conventions/ports-cqrs.md#소셜-로그인-spi-규칙-application의-authportout)
- [query DAO·QueryPort·Result DTO·SearchCondition 소유 규칙 (읽기 계약은 전부 `application-core`가 소유, 구현은 `infrastructure:jpa`)](docs/conventions/ports-cqrs.md#query-daoqueryportresult-dtosearchcondition-소유-규칙-읽기-계약은-전부-application-core가-소유-구현은-infrastructurejpa)
- [write 포트 잔류 판정 기준 (domain repository에 남길 조회의 경계)](docs/conventions/ports-cqrs.md#write-포트-잔류-판정-기준-domain-repository에-남길-조회의-경계)
- [인바운드 포트 ArchUnit 규칙 6종 (완전 매핑 컴파일 게이트)](docs/conventions/ports-cqrs.md#인바운드-포트-archunit-규칙-6종-완전-매핑-컴파일-게이트)
- [application 서비스 CQRS 분리 규칙 (`{도메인}CommandService`/`{도메인}QueryService`)](docs/conventions/ports-cqrs.md#application-서비스-cqrs-분리-규칙-도메인commandservice도메인queryservice)
- [앱 간 타입명 충돌 시 `Management`/`Owner` 한정어 상시 적용 규칙 (Result·Port·UseCase·Service·Command·협력 빈)](docs/conventions/ports-cqrs.md#앱-간-타입명-충돌-시-managementowner-한정어-상시-적용-규칙-resultportusecaseservicecommand협력-빈)
- [조회 포트 소비자별 분할 규칙 (포트명은 반환 Result 계열을 승계 — 챕터 04)](docs/conventions/ports-cqrs.md#조회-포트-소비자별-분할-규칙-포트명은-반환-result-계열을-승계--챕터-04)

### [domain-model.md](docs/conventions/domain-model.md) — 도메인 모델·컨텍스트

- [ID VO(식별자 값 객체) 경계 규칙](docs/conventions/domain-model.md#id-vo식별자-값-객체-경계-규칙)
- [도메인 enum 경계 규칙](docs/conventions/domain-model.md#도메인-enum-경계-규칙)
- [도메인 상태 집합 소유 규칙 (상수 둘 이상의 의미 묶음은 도메인 enum이 소유한다)](docs/conventions/domain-model.md#도메인-상태-집합-소유-규칙-상수-둘-이상의-의미-묶음은-도메인-enum이-소유한다)
- [도메인 컨텍스트 경계 규칙 (ArchUnit 강제 — 봉인 목록 방식)](docs/conventions/domain-model.md#도메인-컨텍스트-경계-규칙-archunit-강제--봉인-목록-방식)
- [인증코드 발송은 발급과 원자적으로 수행하는 규칙 (도메인 서비스에 Sender 포트 주입)](docs/conventions/domain-model.md#인증코드-발송은-발급과-원자적으로-수행하는-규칙-도메인-서비스에-sender-포트-주입)
- [크로스 컨텍스트 후처리를 AFTER_COMMIT 리스너로 이관할 때의 규칙](docs/conventions/domain-model.md#크로스-컨텍스트-후처리를-after_commit-리스너로-이관할-때의-규칙)
- [점주 가게 관리(ceo-api) 소유권 검증 규칙](docs/conventions/domain-model.md#점주-가게-관리ceo-api-소유권-검증-규칙)
- [이미지 변경 승인 워크플로 규칙 (공용 `ApprovalStatus`)](docs/conventions/domain-model.md#이미지-변경-승인-워크플로-규칙-공용-approvalstatus)
- [금칙어 검수 규칙 (read-only `ProhibitedWord` + 공용 Validator)](docs/conventions/domain-model.md#금칙어-검수-규칙-read-only-prohibitedword--공용-validator)
- [요청 인덱스 동기화 규칙 (파생 읽기모델은 원본 전이와 같은 트랜잭션에서 Recorder 경유)](docs/conventions/domain-model.md#요청-인덱스-동기화-규칙-파생-읽기모델은-원본-전이와-같은-트랜잭션에서-recorder-경유)
- [요청 취소 규칙 (CANCELED는 원본 enum에 두고, 대기중만 취소)](docs/conventions/domain-model.md#요청-취소-규칙-canceled는-원본-enum에-두고-대기중만-취소)
- [리포지토리 없는 순수 계산기의 입력은 `{도메인}Context` record로 묶는 규칙](docs/conventions/domain-model.md#리포지토리-없는-순수-계산기의-입력은-도메인context-record로-묶는-규칙)

### [persistence.md](docs/conventions/persistence.md) — 영속성(JPA·QueryDSL)

- [enum ↔ DB 컬럼 매핑 규칙 (엔티티 enum 컬럼은 `String` 필드 + `@Column(columnDefinition = "VARCHAR(n)")`)](docs/conventions/persistence.md#enum--db-컬럼-매핑-규칙-엔티티-enum-컬럼은-string-필드--columncolumndefinition--varcharn)
- [JpaRepository 메서드 선언 금지 규칙 (조건 있는 조회는 QueryDSL 어댑터가 소유)](docs/conventions/persistence.md#jparepository-메서드-선언-금지-규칙-조건-있는-조회는-querydsl-어댑터가-소유)
- [QueryDSL 동적 where 조건 조립 규칙 (`BooleanBuilder` 대신 `BooleanExpression` varargs 헬퍼)](docs/conventions/persistence.md#querydsl-동적-where-조건-조립-규칙-booleanbuilder-대신-booleanexpression-varargs-헬퍼)
- [QueryDSL 조회 종결 형태 규칙 (`selectFrom` 엔티티 로드 · `selectOne` 존재 확인)](docs/conventions/persistence.md#querydsl-조회-종결-형태-규칙-selectfrom-엔티티-로드--selectone-존재-확인)
- [도메인 모델 / JPA 엔티티 분리 규칙 (선별 적용, persistence는 `infrastructure-module`로)](docs/conventions/persistence.md#도메인-모델--jpa-엔티티-분리-규칙-선별-적용-persistence는-infrastructure-module로)
- [낙관적 락 재시도 배치 규칙 (재시도 루프는 트랜잭션 경계 **밖**, 별도 Executor 빈)](docs/conventions/persistence.md#낙관적-락-재시도-배치-규칙-재시도-루프는-트랜잭션-경계-밖-별도-executor-빈)
- [경합 값 쓰기 규칙 (읽고 판정한 뒤 쓰는 값은 잠금·조건부 UPDATE·`@Version` 중 하나를 거친다)](docs/conventions/persistence.md#경합-값-쓰기-규칙-읽고-판정한-뒤-쓰는-값은-잠금조건부-updateversion-중-하나를-거친다)
- [파생 캐시 컬럼 단일 writer 규칙 (원천 하나 · 쓰는 곳 하나)](docs/conventions/persistence.md#파생-캐시-컬럼-단일-writer-규칙-원천-하나--쓰는-곳-하나)

### [api-layer.md](docs/conventions/api-layer.md) — api 계층(컨트롤러·Request·Response)

- [web-api/admin-api response record 도메인 접두어 규칙 (`{도메인}` 접두어 누락 금지)](docs/conventions/api-layer.md#web-apiadmin-api-response-record-도메인-접두어-규칙-도메인-접두어-누락-금지)
- [페이징 응답 공용 제네릭 래퍼 규칙 (`PaginationResponse<T>`)](docs/conventions/api-layer.md#페이징-응답-공용-제네릭-래퍼-규칙-paginationresponset)
- [컨트롤러 조회 파라미터 수신 규칙 (조회 파라미터는 `@ModelAttribute` Request record)](docs/conventions/api-layer.md#컨트롤러-조회-파라미터-수신-규칙-조회-파라미터는-modelattribute-request-record)
- [컨트롤러 `@PathVariable` 식별자 명명 규칙 (`{id}`로 통일)](docs/conventions/api-layer.md#컨트롤러-pathvariable-식별자-명명-규칙-id로-통일)
- [컨트롤러 미사용 `@PathVariable` 경로 평탄화 규칙](docs/conventions/api-layer.md#컨트롤러-미사용-pathvariable-경로-평탄화-규칙)
- [컨트롤러 분할 기준 (하위 리소스별로 나눈다)](docs/conventions/api-layer.md#컨트롤러-분할-기준-하위-리소스별로-나눈다)
- [Request/Response record `@Schema` 문서화 규칙](docs/conventions/api-layer.md#requestresponse-record-schema-문서화-규칙)
- [Response record 정적 팩토리 시그니처 줄바꿈 규칙](docs/conventions/api-layer.md#response-record-정적-팩토리-시그니처-줄바꿈-규칙)
- [api 모듈 QueryDSL·infra 전면 금지 규칙 (ArchUnit 강제 — 챕터 04로 완료)](docs/conventions/api-layer.md#api-모듈-querydslinfra-전면-금지-규칙-archunit-강제--챕터-04로-완료)
- [응답 record 파일/이미지 필드 URL 규칙 (`~FileId` 노출 금지, 표시용 URL만)](docs/conventions/api-layer.md#응답-record-파일이미지-필드-url-규칙-fileid-노출-금지-표시용-url만)
- [파일 URL 조립 위치 규칙 (query DAO가 `FileUrlResolver`로 완성)](docs/conventions/api-layer.md#파일-url-조립-위치-규칙-query-dao가-fileurlresolver로-완성)
- [등록(POST) API 응답 본문 규칙 (생성된 `Long` id만 반환)](docs/conventions/api-layer.md#등록post-api-응답-본문-규칙-생성된-long-id만-반환)
- [집합 불변식 설정 컬렉션은 replace-all PUT으로 교체하는 규칙](docs/conventions/api-layer.md#집합-불변식-설정-컬렉션은-replace-all-put으로-교체하는-규칙)

### [errors.md](docs/conventions/errors.md) — 예외·에러코드

- [예외·에러코드 소유 규칙 (`ErrorCodeSpec` 공통 계약 + `BusinessException` 단일 계층)](docs/conventions/errors.md#예외에러코드-소유-규칙-errorcodespec-공통-계약--businessexception-단일-계층)

### [code-style.md](docs/conventions/code-style.md) — 코드 스타일·네이밍

- [접근 제어자 규칙 (내부 구현은 package-private)](docs/conventions/code-style.md#접근-제어자-규칙-내부-구현은-package-private)
- [admin 전용 네이밍 규칙 (메서드·타입명에 admin-flavor `Admin` 접두·접미·중간어 금지)](docs/conventions/code-style.md#admin-전용-네이밍-규칙-메서드타입명에-admin-flavor-admin-접두접미중간어-금지)
- [결과 DTO 접미어 규칙 (`Result`로 통일, `Dto` 금지)](docs/conventions/code-style.md#결과-dto-접미어-규칙-result로-통일-dto-금지)
- [Command/DTO 네이밍 순서 규칙 (`{도메인}{동작}` 형태)](docs/conventions/code-style.md#commanddto-네이밍-순서-규칙-도메인동작-형태)
- [DTO 조립 규칙 (`new` 직접 호출 지양)](docs/conventions/code-style.md#dto-조립-규칙-new-직접-호출-지양)
- [command/DTO 지역 변수 추출 규칙 (호출 인자로 인라인 조립 지양)](docs/conventions/code-style.md#commanddto-지역-변수-추출-규칙-호출-인자로-인라인-조립-지양)
- [record 파일 분리 규칙 (중첩 record 선언 지양)](docs/conventions/code-style.md#record-파일-분리-규칙-중첩-record-선언-지양)
- [java 주석 금지 규칙 (설계 근거는 `AGENTS.md`·`docs/domain`이 소유한다)](docs/conventions/code-style.md#java-주석-금지-규칙-설계-근거는-agentsmddocsdomain이-소유한다)
- [설정·빌드 스크립트 주석 규칙 (`application*.yml` · `build.gradle`)](docs/conventions/code-style.md#설정빌드-스크립트-주석-규칙-applicationyml--buildgradle)
- [코딩 스타일 (import 순서)](docs/conventions/code-style.md#코딩-스타일-import-순서)
- [채널 도메인 어휘 통일 규칙 (`mail`/`sms` — 타입·식별자 어휘. 패키지는 업무 이름)](docs/conventions/code-style.md#채널-도메인-어휘-통일-규칙-mailsms--타입식별자-어휘-패키지는-업무-이름)
