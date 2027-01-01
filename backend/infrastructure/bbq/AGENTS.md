<!-- Parent: ../../AGENTS.md -->

# infrastructure:bbq

배치 전용 BBQ 메뉴 수집 어댑터 모듈(`java-library`). 아웃바운드 계약 `BbqMenuPort`·`RemoteImagePort`(`batch-application`의 `com.tastyhouse.application.crawling.bbq.port.out` — 앱 마커 제거 전에는 `application`)를 각각 `BbqMenuAdapter`·`RemoteImageDownloader`가 구현한다.

## 이 모듈이 `crawling`에서 갈라진 이유 (2026-09-26)

과거에는 행정동 경계 수집과 함께 `infrastructure:crawling` 한 모듈에 있었다. 두 수집은 HTTP 클라이언트·구현 포트·yml 접두사·소비 유스케이스를 하나도 공유하지 않아 `bbq`·`admdongkor` 두 모듈로 나눴다. 근거와 "클래스패스 이득은 없다"는 판단은 `../admdongkor/AGENTS.md`의 같은 절에 있다.

**`RemoteImageDownloader`는 세 번째 책임이 아니라 BBQ 덩어리다.** 구현하는 포트 `RemoteImagePort`가 BBQ 패키지(`crawling.bbq.port.out`) 소유이고, 소비자도 `BbqService`(BBQ 메뉴 이미지 수집) 하나뿐이다. 판정 기준은 "어느 포트를 구현하는가"다. 다른 수집이 원격 이미지 다운로드를 필요로 하게 되면 그때 포트를 공용 위치로 올리고 이 클래스의 소속을 다시 판단한다.

## 무엇을 소유하는가

```
com.tastyhouse.infrastructure.bbq/
├── BbqModuleConfig.java  @Configuration(proxyBeanMethods = false) + @EnableConfigurationProperties(BbqProperties) — 스캔 없음(앱 ModuleScanConfig가 com.tastyhouse.infrastructure를 스캔). imports 제거로 BbqModuleAutoConfiguration에서 리네임
├── BbqApiClient.java                 BBQ 메뉴 API 호출 (RestClient, 동기)
├── BbqMenuAdapter.java               BbqMenuPort 구현
├── BbqProperties.java                bbq.api.* (base-url만 — timeoutSeconds는 삭제됨)
├── RemoteImageDownloader.java        RemoteImagePort 구현 — 원격 이미지 다운로드(I/O만). 본문·Content-Type·파일명을 DownloadedImage로 돌려준다 (RestClient, per-client 5s/30s, 10MB 응답 상한)
└── BbqMenuCategoryResponse · BbqMenuResponse · BbqMenuSubOptionResponse  wire DTO — package-private
```

패키지 루트는 `com.tastyhouse.infrastructure.bbq`다. 포트·DTO 계약은 전부 `application` 소유이고, 외부 API wire DTO는 루트 패키지에 package-private으로 두며 `dto/` 하위 패키지는 없다(아래 봉인·가드 목록). ([결정 0040](../../AGENTS.md#decision-0040))

## 어느 앱이 의존하는가

**batch-module 하나뿐이다**(`runtimeOnly project(':infrastructure:bbq')`). 클래스패스에 실리면 batch `ModuleScanConfig`의 `com.tastyhouse.infrastructure` 스캔으로 등록되므로 `@Import`는 없다(설정 클래스는 `BbqModuleConfig`). batch는 이 모듈을 경유해 코어 `infrastructure:restclient`(`RestClient.Builder` customizer뿐 — 예외·에러코드 없음)를 전이로 받는다.

## yml — `application-bbq.yml`

**batch-module만** `spring.config.import`로 로딩한다(분리 전 파일명은 `application-crawling.yml`). `bbq.api.base-url` 하나를 담는다. **접두사는 분리 때 `crawling.bbq.api` → `bbq.api`로 바뀌었다** — 환경변수 오버라이드가 없는 값이라 yml 한 줄만 따라 바뀌었다. **`BbqProperties.timeoutSeconds`는 삭제됐다** — yml에서 한 번도 지정된 적이 없어 값이 항상 기본 10초였고, 이는 코어 `RestClientConfig`의 전역 read 타임아웃(10초)과 같았다. 남겨 두면 그 값을 쓰기 위한 per-client `requestFactory` override가 필요해 `MockRestServiceServer` 기반 단위 테스트가 불가능해지므로 삭제하고 전역 타임아웃에 맡겼다.

**yml import 누락은 기동으로 드러나지 않는다.** `baseUrl`에 기본값이 없어 null이 되지만 부팅은 성공하고, 실패는 BBQ 동기화 잡이 실제로 돌 때 `null/api/...` URL로 드러난다. batch `application.yml`의 import 줄을 지우지 않는다.

## 테스트

`src/test/.../external/bbq/BbqApiClientTest`는 **`MockRestServiceServer.bindTo(RestClient.builder())` 기반 단위 테스트(3건)로 교체됐다** — 과거 실네트워크(bbq.co.kr) 호출을 `@Disabled`로 빌드 게이트에서 제외하던 `@SpringBootTest`를 대체한다. `BbqApiClient`가 동기 메서드로 전환되고 per-client `requestFactory` override가 사라져(위 §yml) 스프링 컨텍스트 없이 생성자 직접 호출 + 목 서버 바인딩만으로 검증할 수 있게 됐다.

`BbqMenuAdapterTest`도 같은 방식이며, 실제 응답 형태의 옵션 JSON이 `fetchMenuSubOptions` 결과로 옮겨지는지 확인한다: `isHidden`이 `true`면 숨김, `false`이거나 키가 없으면 숨김 아님, `addPrice: null`은 null 그대로.

## Dependencies

### Internal
- `infrastructure:restclient` (implementation) — `RestClient.Builder` customizer만(예외·에러코드는 두지 않는다 — 실패 코드는 번역하는 application 모듈의 에러코드 enum이 소유)
- `batch-application` (implementation, 앱 마커 제거로 `:application-core`에서 변경) — 구현하는 아웃바운드 계약 `BbqMenuPort`·`RemoteImagePort`와 포트 DTO의 소유 모듈. adapter → port 방향이며 순환이 아니다. batch 전용 포트라 batch 앱 모듈이 소유한다
- `domain` 의존은 없다(`build.gradle`은 `restclient`·`batch-application`만 선언). 이 모듈은 에러코드를 참조하지 않는다

### External
- webflux 없음 — BBQ API 호출은 **동기 `RestClient`**(`BbqApiClient`의 `getMenuCategories`·`getMenusByCategoryId`·`getMenuDetail`·`getMenuSubOptions` 4개 메서드, 과거 Mono 반환 + `...Sync()` 래퍼는 제거됐다). 코어 `infrastructure:restclient`가 `api`로 노출하는 `spring-web`·`spring-boot-starter-json`을 전이로 받는다. `RemoteImageDownloader`도 RestClient(`exchange()`로 상태·헤더·본문을 직접 읽는다)를 쓴다.

## 주의

- **이 모듈은 실행 단위가 아니다** — `bootJar` 비활성 + plain jar.
- **크롤링 대상은 남의 서비스다** — `base-url`·응답 형태가 예고 없이 바뀔 수 있고, 그 실패는 빌드가 아니라 배치 실행에서 드러난다. 배치 잡은 실패를 잡아 로그로 남기고 다음 주기에 재실행하는 잡 단위 격리가 정상 설계다.
- **application 쪽 패키지명에는 `crawling`이 남아 있다**(`com.tastyhouse.application.crawling.bbq`). 이번 분리는 infrastructure 모듈만 대상이었으며, application 패키지 평탄화는 후속 판단 항목이다.
- **`RemoteImageDownloader`는 URI를 문자열이 아니라 `URI.create(imageUrl)`로 넘긴다** — `.uri(String)` 오버로드는 URI 템플릿 확장 과정에서 `%`를 재인코딩하므로, 원격 이미지 URL이 이미 퍼센트 인코딩(`%20`·한글 인코딩 등)돼 있으면 이중 인코딩되어 404가 났다. `URI.create(...)`로 넘기면 그 문자열을 있는 그대로 쓴다.
- **`RemoteImageDownloader`는 응답 크기 상한(10MB, `FileUploadService` 업로드 한도와 동일)을 둔다** — `exchange()`로 응답을 받아 초과하면 `ImageDownloadResult.failed(ImageDownloadFailure.SIZE_EXCEEDED)`를 돌려주고, `BbqService`(batch-application)가 `ApplicationErrorCode.FILE_SIZE_EXCEEDED`로 번역한다(어댑터는 예외를 던지지 않는다). `RestClient`에는 버퍼 상한이 없으므로 어댑터가 직접 응답 크기를 제한한다. 그 밖의 계약은 무변경 — 비정상 상태는 `ImageDownloadFailure.EMPTY`(번역 시 `FILE_EMPTY`), 그 밖의 IO 실패는 `RuntimeException`으로 던진다.

## 봉인·가드 목록

<!-- 분류 A. 코드 변경을 금지·제약하는 항목. 역참조 앵커 필수 -->

### 자바 패키지 `com.tastyhouse.infrastructure.bbq` 봉인

**대상**: `backend/infrastructure/bbq/src/main/java/com/tastyhouse/infrastructure/bbq/`

이 모듈의 루트는 `com.tastyhouse.infrastructure.bbq`이고 main 클래스는 전부 그 아래에 있어야 한다 — `backend/infrastructure/bbq/src/test/java/com/tastyhouse/infrastructure/bbq/architecture/VendorLayerRulesTest.java` → `shouldResideInModuleRootPackage`이 강제한다. 옛 위치 `external.crawling`으로도 되돌리지 않는다. ([결정 0037](../../AGENTS.md#decision-0037))

### 진입 설정은 아무것도 스캔하지 않는다

이 모듈의 설정 클래스는 **아무것도 스캔하지 않는다**(`@ComponentScan` 없음 — `@EnableConfigurationProperties`만 갖는 `{X}ModuleConfig`). 스캔은 앱 부트스트랩의 중첩 `ModuleScanConfig`가 `com.tastyhouse.infrastructure`를 통째로 하므로, 형제 모듈이 같은 클래스패스에 있으면 그 빈도 **함께 등록되는 것이 정상**이다("클래스패스 존재 = 활성화"). 형제 모듈을 안 싣고 싶으면 의존(조립 스타터의 `runtimeOnly`)에서 뺀다. 이 모듈에 `@ComponentScan`을 되살리지 않는다(앱 스캔과 이중이 된다).

**대상**: `backend/infrastructure/bbq/src/main/java/com/tastyhouse/infrastructure/bbq/BbqModuleConfig.java`

### 최상위 클래스에 `public`을 붙이지 않는다 (package-private 적용)

**대상**: `backend/infrastructure/bbq/src/main/java/com/tastyhouse/infrastructure/bbq/` 의 모든 최상위 타입 · 가드 `backend/infrastructure/bbq/src/test/java/com/tastyhouse/infrastructure/bbq/architecture/VendorLayerRulesTest.java` → `topLevelClassesShouldNotBePublic`

이 모듈의 최상위 타입은 전부 package-private이다(허용 목록 없음). 앱이 이 모듈을 타입 이름으로 부르지 않고 `ModuleScanConfig`의 문자열 스캔으로만 조립하며, 소비자는 `application`이 소유한 포트로만 주입받기 때문이다. `public`을 붙이면 다른 모듈이 구현에 직접 결합할 수 있게 되므로 가드가 `build/classes/java/main`의 최상위 클래스를 검사해 빌드를 실패시킨다. 생성자·메서드의 `public`은 유지한다.

외부 API wire DTO(`BbqMenuCategoryResponse`·`BbqMenuResponse`·`BbqMenuSubOptionResponse`)도 예외가 아니다. **`{루트}.dto` 하위 패키지로 되돌리지 않는다** — package-private 타입은 같은 패키지에서만 보이므로, 그 DTO를 쓰는 Client와 같은 루트 패키지에 있어야 한다. Jackson은 별도 가시성 설정 없이(기본 `CAN_OVERRIDE_ACCESS_MODIFIERS`) package-private record를 (역)직렬화한다. `BbqApiClientTest`가 역직렬화를 확인한다. 근거와 전체 범주는 `backend/docs/conventions/code-style.md`의 "접근 제어자 규칙 (내부 구현은 package-private)" 절.

### wire DTO의 `@JsonProperty` 키는 네이밍 정리 대상이 아니다

**대상**: `backend/infrastructure/bbq/src/main/java/com/tastyhouse/infrastructure/bbq/BbqMenuSubOptionResponse.java` → `SubOptionItemDetailResponse.hidden` 등 이 모듈 wire DTO의 모든 `@JsonProperty`

키 문자열은 외부 API와의 계약이다. 자바 필드명은 `is` 접두사 없이 쓰더라도 키는 외부가 보내는 그대로(`isHidden`·`isSoldOut`) 둔다. 키가 달라도 오류가 나지 않고 값만 비어, 외부가 숨긴 옵션이 "숨김 아님"으로 처리된다. `BbqMenuAdapterTest`가 `isHidden`을 확인한다. ([결정 0137](../../../docs/domain/product.md#decision-0137))

## 코드 주석에서 이관된 설계 근거

<!-- 분류 B. 모듈 구조와 그 근거 -->

### `BbqApiClient`는 포트 계약에 올리지 않는다

**대상**: `backend/infrastructure/bbq/src/main/java/com/tastyhouse/infrastructure/bbq/BbqMenuAdapter.java`
→ 클래스 전체

`BbqMenuAdapter`는 `BbqMenuPort`의 구현으로, BBQ wire DTO를 application 계약 타입으로 변환한다. 변환 로직은 이전에 `BbqService`가 갖고 있던 `convertToProduct*` 메서드를 그대로 옮긴 것이며, **값 매핑(널 `Boolean` → primitive 기본값 등)은 동작을 바꾸지 않도록 원본과 동일하다.**

`BbqApiClient`는 이 어댑터의 **내부 협력자로 남는다** — BBQ wire DTO가 시그니처에 드러나므로 포트 계약에 올릴 수 없다(과거에는 `WebClient`·`Mono` 같은 반응형 타입이 그 이유였으나, RestClient 전환으로 동기 메서드가 되면서 지금 남은 이유는 wire DTO 노출이다). 크롤링 응답 형태를 바꾸는 작업에서 이 클라이언트를 포트로 승격하고 싶어지면, wire DTO가 application 계층으로 새어 나간다는 점을 먼저 본다.

### 어댑터는 I/O만 하고, 업로드 조율은 `BbqService`가 한다

**대상**: `backend/infrastructure/bbq/src/main/java/com/tastyhouse/infrastructure/bbq/RemoteImageDownloader.java`
→ `download(String)` · `backend/batch-application/src/main/java/com/tastyhouse/application/crawling/bbq/BbqService.java` → `uploadRemoteImage`(앱 마커 제거로 `backend/application-core/...`에서 이동)

`RemoteImageDownloader`는 HTTP로 이미지를 받아 본문·미디어 타입·파일명(URL 마지막 경로 세그먼트에서 `?` 이후를 자른 값, 퍼센트 인코딩 보존)을 `DownloadedImage`로 돌려주는 데서 끝난다. **도메인 서비스 `FileUploadService`를 주입받지 않는다.** 과거에는 이 어댑터가 `uploadFromUrl`로 "다운로드 → `FileUploadCommand` 조립 → `FileUploadService.upload`"를 직접 조율해, 아웃바운드 어댑터가 유스케이스 흐름을 소유하고 persistence가 등록하는 `FileUploadService` 빈에 런타임으로 묶여 있었다. 그 흐름은 유스케이스 `BbqService`로 올렸다(동작 무변경 — 예외 종류·10MB 상한·`@Transactional` 경계 동일). 어댑터에 업로드·저장 호출을 되살리지 않는다. 파일명 추출은 URL 해석이라 어댑터에 남긴다.

### `RemoteImageDownloader`의 패키지 이력

**대상**: `backend/infrastructure/bbq/src/main/java/com/tastyhouse/infrastructure/bbq/RemoteImageDownloader.java`

`external.file.RemoteImageDownloader`로 되돌리지 않는다 — 코어가 `external.file`을 스캔하던 구조에서는 admin/ceo에도 이 빈이 동반 스캔됐다. 소유 모듈(`infrastructure:bbq`)의 루트 패키지 `com.tastyhouse.infrastructure.bbq`에 둔다.
