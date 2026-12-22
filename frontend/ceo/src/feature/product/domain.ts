// 점주 품절·숨김 도메인 모델 — UI 가 import 하는 유일한 타입.
// DTO(`*.dto.ts`)는 이 경계를 넘지 않는다. 이번 응답은 필드가 그대로 대응해
// DTO → domain 변환이 없으므로 `product.service.ts` 를 두지 않는다.

export type { AllergenCode, ProductOptionType, ProductReleaseTarget } from "@/api/product/product.dto";

import type { AllergenCode, ProductOptionType } from "@/api/product/product.dto";

export interface AvailabilityMenuRow {
  id: number;
  name: string;
  originalPrice: number;
  discountPrice: number | null;
  imageUrl: string | null;
  soldOut: boolean;
  /** ISO-8601. null 이면 무기한 품절 또는 판매중 */
  soldOutUntil: string | null;
  visible: boolean;
  /** 사장님 추천 메뉴 */
  representative: boolean;
  sort: number;
}

export interface AvailabilityMenuGroup {
  /** 카테고리 미지정 메뉴는 null */
  categoryId: number | null;
  categoryName: string | null;
  sort: number;
  products: AvailabilityMenuRow[];
}

export interface AvailabilityOptionRow {
  id: number;
  optionType: ProductOptionType;
  name: string;
  additionalPrice: number;
  soldOut: boolean;
  soldOutUntil: string | null;
  visible: boolean;
  sort: number;
}

export interface AvailabilityOptionGroup {
  optionGroupId: number;
  optionType: ProductOptionType;
  name: string;
  required: boolean;
  minSelect: number | null;
  maxSelect: number | null;
  linkedProductNames: string[];
  sort: number;
  options: AvailabilityOptionRow[];
}

/** 일괄 처리 결과. 부분실패는 `failed` 에 담겨 HTTP 200 으로 돌아온다 */
export interface AvailabilityChangeOutcome {
  succeededIds: number[];
  failed: { id: number; name: string | null; errorCode: string; message: string }[];
}

/** 선택 대상. 옵션은 id 만으로 갈래를 알 수 없어 `optionType` 을 함께 들고 다닌다 */
export interface OptionSelection {
  optionId: number;
  optionType: ProductOptionType;
}

/** 화면 탭. 메뉴/옵션은 조회 엔드포인트가 달라 URL 파라미터로 관리한다 */
export type AvailabilityTab = "menu" | "option";

// =====================================================================================
// 점주 메뉴·옵션 관리 도메인 모델 (`docs/tasks/frontend.md` §3~§5)
//
// 위 품절·숨김과 마찬가지로 DTO 필드가 1:1 대응해 변환 계층(`product.service.ts`)을 두지 않고
// `re-export` 로 이름만 도메인 쪽 명칭에 맞춘다.
// =====================================================================================

export type {
  ApprovalStatus,
  ProductExposureDayType,
  ProductHiddenReason,
  ProductOptionGroupMergeDiffType,
  ProductOptionGroupMergeEntryType,
  ProductOptionGroupType,
  VegetarianType,
} from "@/api/product/product.dto";

import type {
  ApprovalStatus,
  ProductExposureDayType,
  ProductHiddenReason,
  ProductOptionGroupMergeDiffType,
  ProductOptionGroupMergeEntryType,
  ProductOptionGroupType,
  VegetarianType,
} from "@/api/product/product.dto";

/** 메뉴그룹(카테고리) */
export interface MenuCategory {
  id: number;
  name: string;
  description: string | null;
  sort: number;
}

/** 메뉴판 목록의 메뉴 한 줄. 품절·숨김 화면의 행과 필드가 같아 그 타입을 그대로 쓴다 */
export type MenuBoardRow = AvailabilityMenuRow;

/** 메뉴판 목록의 그룹. 드래그 정렬 단위 */
export type MenuBoardGroup = AvailabilityMenuGroup;

export interface MenuDetail {
  id: number;
  shopId: number;
  productCategoryId: number | null;
  productCategoryName: string | null;
  name: string;
  composition: string | null;
  description: string | null;
  /** 중량 표기(치킨 등 법정 의무표시). 미입력이면 null */
  weightText: string | null;
  originalPrice: number;
  discountPrice: number | null;
  singleServing: boolean;
  spiciness: number | null;
  representative: boolean;
  ratingExcluded: boolean;
  soldOut: boolean;
  visible: boolean;
  imageUrl: string | null;
  vegetarianType: VegetarianType | null;
  /** 노출기간(요일·시간대 또는 기간)이 설정되어 있는지 여부. 상세값은 `MenuExposure` 조회로 얻는다 */
  exposureScheduled: boolean;
}

// ===== 옵션그룹 · 옵션 =====

export interface MenuOption {
  id: number;
  name: string;
  additionalPrice: number;
  sort: number;
  soldOut: boolean;
  /** 감춘(삭제한) 옵션도 목록에 내려오므로 화면이 이 값으로 걸러낸다 */
  visible: boolean;
  /** 일회용컵 제공 개수. 보증금 옵션에만 값이 있다 */
  cupCount: number | null;
  /** 서버가 `cupCount × 요율` 로 계산해 내려준 보증금. 표시의 진실원 */
  depositAmount: number | null;
  /** 개인컵 사용 옵션의 할인 금액. 보증금이 아니라 상품 할인 축이다 */
  personalCupDiscountAmount: number | null;
}

export interface MenuOptionGroup {
  id: number;
  name: string;
  /** 옵션그룹 유형. 레거시 그룹은 `NORMAL` */
  groupType: ProductOptionGroupType;
  /** 감춘(삭제한) 그룹도 목록에 내려오므로 화면이 이 값으로 걸러낸다 */
  visible: boolean;
  description: string | null;
  required: boolean;
  multipleSelect: boolean;
  minSelect: number | null;
  maxSelect: number | null;
  sort: number;
  /** 연결된 메뉴 수. 0 이 될 수 없다(마지막 연결 해제는 서버가 막는다) */
  linkedProductCount: number;
  options: MenuOption[];
}

export interface LinkedProductSummary {
  id: number;
  name: string;
}

// ===== 노출기간 =====

export interface MenuExposureHour {
  dayType: ProductExposureDayType;
  /** 비어 있으면 종일 */
  startTime: string | null;
  endTime: string | null;
}

export interface MenuExposure {
  startDate: string | null;
  endDate: string | null;
  hours: MenuExposureHour[];
  exposedNow: boolean;
  hiddenReason: ProductHiddenReason | null;
}

/**
 * 요일 선택 방식.
 *
 * 묶음(`DAILY`/`WEEKDAY`/`WEEKEND`/`HOLIDAY`)과 개별 요일은 **혼용할 수 없다**
 * (`PRODUCT_EXPOSURE_DAY_TYPE_MIXED`). UI 가 라디오로 방식을 먼저 고르게 해
 * 애초에 섞을 수 없게 만들고 서버 에러에 의존하지 않는다.
 */
export type ExposureDaySelectionMode = "PRESET" | "INDIVIDUAL";

// ===== 이미지 · 채식 (승인 워크플로) =====

export interface MenuImage {
  id: number;
  imageUrl: string;
  sort: number;
}

export interface MenuImageChangeRequest {
  id: number;
  status: ApprovalStatus;
  imageUrl: string | null;
  rejectReason: string | null;
  requestedAt: string;
}

export interface MenuImageList {
  images: MenuImage[];
  /** 요청 이력 전체 */
  requests: MenuImageChangeRequest[];
  /** 검수 대기·반려 중인 요청. 없으면 null — `MenuVegetarian.pendingRequest` 와 같은 규약 */
  pendingRequest: MenuImageChangeRequest | null;
}

export interface MenuVegetarianRequest {
  id: number;
  vegetarianType: VegetarianType;
  ingredients: string | null;
  description: string | null;
  status: ApprovalStatus;
  rejectReason: string | null;
}

export interface MenuVegetarian {
  vegetarianType: VegetarianType | null;
  /** 요청 이력 전체 */
  requests: MenuVegetarianRequest[];
  /** 검수 대기·반려 중인 요청. 없으면 null — `MenuImageList.pendingRequest` 와 같은 규약 */
  pendingRequest: MenuVegetarianRequest | null;
  /** 가게 카테고리가 채식 불가면 false — 서버 판정을 그대로 쓴다 */
  changeable: boolean;
}

// =====================================================================================
// 옵션그룹 합치기 도메인 모델 (`docs/tasks/frontend.md` §2)
//
// 이 화면도 DTO 필드가 1:1 대응해 변환 계층을 두지 않고 이름만 도메인 쪽으로 맞춰 재노출한다.
// =====================================================================================

/** 합치기 화면의 모드. `?mode=` searchParam 으로 구동한다 */
export type OptionGroupMergeMode = "RECOMMENDED" | "MANUAL";

export interface OptionGroupMergeSuggestionOption {
  id: number;
  name: string;
  additionalPrice: number;
}

export interface OptionGroupMergeSuggestionGroup {
  id: number;
  linkedProductCount: number;
  linkedProductNames: string[];
}

export interface OptionGroupMergeSuggestion {
  /** 서버가 발급한 불투명 토큰. 클라이언트는 해석하지 않고 제외 요청에 그대로 되돌려준다 */
  signature: string;
  name: string;
  minSelect: number | null;
  maxSelect: number | null;
  groupCount: number;
  linkedProductCount: number;
  options: OptionGroupMergeSuggestionOption[];
  groups: OptionGroupMergeSuggestionGroup[];
}

export interface OptionGroupMergePreviewOption {
  id: number;
  name: string;
  additionalPrice: number;
  soldOut: boolean;
  visible: boolean;
  diffType: ProductOptionGroupMergeDiffType;
}

export interface OptionGroupMergePreviewItem {
  id: number;
  name: string;
  description: string | null;
  required: boolean;
  multipleSelect: boolean;
  minSelect: number | null;
  maxSelect: number | null;
  linkedProductNames: string[];
  nameDiffers: boolean;
  minSelectDiffers: boolean;
  maxSelectDiffers: boolean;
  options: OptionGroupMergePreviewOption[];
}

export interface OptionGroupMergePreview {
  base: OptionGroupMergePreviewItem;
  candidates: OptionGroupMergePreviewItem[];
  /** 합치기 버튼 활성 여부. 서버의 사전 검증 결과이므로 프론트가 다시 판정하지 않는다 */
  mergeable: boolean;
  blockedReason: string | null;
}

/** 합치기 실행 입력. `entryType` 은 서버 이력에 남는 진입 경로다 */
export interface OptionGroupMergeInput {
  baseOptionGroupId: number;
  optionGroupIds: number[];
  entryType: ProductOptionGroupMergeEntryType;
}

// ===== 영양성분·알레르기 (법정 표시 의무) =====

/** 알레르기 체크박스 한 칸. 목록은 서버가 공급하므로 화면이 코드→라벨 표를 갖지 않는다 */
export interface AllergenOption {
  code: AllergenCode;
  label: string;
}

/**
 * 메뉴 영양성분·알레르기. 미입력 메뉴는 아예 없다(조회 시 null).
 *
 * 필수 5종(`calorie`·`sugars`·`protein`·`saturatedFat`·`natrium`)은 전부 채우거나 전부 비운다.
 */
export interface MenuNutrition {
  servingSize: string | null;
  totalAmount: string | null;
  flavor: string | null;
  size: string | null;
  /** 열량 (kcal, 필수 5종) */
  calorie: number | null;
  /** 당류 (g, 필수 5종) */
  sugars: number | null;
  /** 단백질 (g, 필수 5종) */
  protein: number | null;
  /** 포화지방 (g, 필수 5종) */
  saturatedFat: number | null;
  /** 나트륨 (mg, 필수 5종) */
  natrium: number | null;
  carbohydrate: number | null;
  cholesterol: number | null;
  fat: number | null;
  transFat: number | null;
  caffeine: number | null;
  setMenu: boolean;
  allergens: AllergenCode[];
}

// ===== 가격 체계 확장 (가격명 + 채널별 가격) =====

/**
 * 메뉴 가격 한 행.
 *
 * 한 메뉴가 `(가격명, 배달가, 매장가, 픽업가)` 행을 여러 개 갖는다 — "보통/곱빼기"를 옵션그룹
 * 추가금으로 우회하던 구조를 대체한다. 가격명은 행이 1개면 불필요하고, 2개 이상이면 필수다.
 *
 * `storePrice`·`pickupPrice` 는 **매장가격 인증이 승인된 가게만** 설정할 수 있어 미인증 가게는
 * 항상 `null` 이다(`backend.md` §설계 판단).
 */
export interface MenuPrice {
  id: number;
  /** `null` 이면 단일 가격 — 손님 화면에 하위 항목으로 표시되지 않는다 */
  priceName: string | null;
  deliveryPrice: number;
  /** 표시 전용 — "매장과 같은 가격" 뱃지의 근거일 뿐 결제에 쓰이지 않는다 */
  storePrice: number | null;
  pickupPrice: number | null;
  sort: number;
}

/** 매장가격 인증 요청의 검수 상태. `SHOP_REQUEST_INDEX` 의 상태값을 그대로 쓴다 */
export type StorePriceVerificationStatus = "PENDING" | "IN_PROGRESS" | "APPROVED" | "REJECTED" | "CANCELED";

/** 미인증 사유 코드. 문구는 `STORE_PRICE_VERIFICATION_COPY.REASON_*` 가 갖는다 */
export type StorePriceUnverifiedReason = "DELIVERY_PRICE_HIGHER_THAN_STORE" | "STORE_PRICE_NOT_REGISTERED";

export interface StorePriceUnverifiedItem {
  productId: number;
  productName: string;
  reason: StorePriceUnverifiedReason;
}

/**
 * 매장가격 인증 상태.
 *
 * `verified` 가 곧 **인증 ON/OFF** 이고, 매장가·픽업가 입력란의 활성 여부를 이 값 하나가 정한다.
 * 아직 요청한 적이 없는 가게는 `id`·`status` 가 `null` 이면서 `verified: false` 다.
 */
export interface StorePriceVerification {
  id: number | null;
  status: StorePriceVerificationStatus | null;
  verified: boolean;
  rejectReason: string | null;
  unverifiedItems: StorePriceUnverifiedItem[];
}

// =====================================================================================
// 메뉴 정보에 대한 고객 의견 (점주 확인) · 메뉴-가게 연결
// 위 영역들과 마찬가지로 DTO 필드가 1:1 대응해 변환 계층을 두지 않는다.
// =====================================================================================

export type { ProductFeedbackType } from "@/api/product/product.dto";

import type { ProductFeedbackType } from "@/api/product/product.dto";

/**
 * 유형별로 집계된 고객 의견 한 줄.
 *
 * **제보자 정보가 없다** — 응답에 담기지 않으므로 화면도 표시하지 않는다.
 */
export interface CustomerFeedback {
  productId: number;
  productName: string;
  feedbackType: ProductFeedbackType;
  /** 지난 한 주 동안 같은 유형으로 접수된 건수 */
  count: number;
  /** `ETC` 유형의 서술 내용 (최대 10건). 다른 유형은 빈 배열 */
  contents: string[];
}

/** 메뉴-가게 연결 후보. 점주 소유 전체 가게가 `linked` 와 함께 내려온다 */
export interface ProductShopLink {
  shopId: number;
  shopName: string;
  /** 연결돼 있지 않으면 null */
  productCategoryId: number | null;
  productCategoryName: string | null;
  linked: boolean;
}

/** 연결 변경 시트가 저장할 한 건. 메뉴그룹은 필수라 null 이 될 수 없다 */
export interface ProductShopLinkInput {
  shopId: number;
  productCategoryId: number;
}

/**
 * 불러올 수 있는 메뉴 한 줄.
 *
 * `shopId` 는 **이 메뉴가 원래 있던 가게**다 — 화면이 출처를 밝히는 데 쓴다.
 * 불러오기 API 는 메뉴 id 와 대상 가게만 필요해 이 값을 보내지는 않는다.
 */
export interface ImportableProduct {
  productId: number;
  name: string;
  originalPrice: number;
  imageUrl: string | null;
  shopId: number;
}
