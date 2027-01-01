-- 메뉴 정가를 기본 가격 행과 맞추는 데이터 보정
-- 종류: 데이터 보정
-- 적용 시점: 배포 전. 새 코드는 가격 행이 없는 메뉴의 주문을 404로 거절하므로 B1로 M1을 0으로 만든 뒤 배포한다.
--            옛 코드가 적용과 배포 사이에 다시 어긋나게 쓸 수 있으므로, 배포 뒤 M1·M2를 한 번 더 확인한다.
-- 실행: 위에서부터 한 단계씩 실행하고 결과를 확인한다. 운영 DB에서 파일을 통째로 실행하지 않는다.
--       M1~M3 결과를 확인한 뒤 B1·B2를 적용한다. 운영 DB에서는 먼저 PRODUCT, PRODUCT_PRICE를 백업한다.

-- ============================================================
-- M1. 가격 행이 하나도 없는 활성 상품 수
--     (admin·ceo·batch 생성 경로가 가격 행을 만들지 않은 결과)
-- ============================================================
SELECT COUNT(*) AS products_without_price_row
FROM PRODUCT p
WHERE p.is_deleted = 0
  AND NOT EXISTS (SELECT 1 FROM PRODUCT_PRICE pp WHERE pp.product_id = p.id);

-- ============================================================
-- M2. 정가(PRODUCT.original_price)와 기본 가격 행(sort, id 최소) 배달가가 다른 상품
-- ============================================================
SELECT p.id, p.shop_id, p.original_price, p.discount_price, base.delivery_price AS base_delivery_price
FROM PRODUCT p
JOIN (
    SELECT product_id, delivery_price
    FROM (
        SELECT pp.product_id, pp.delivery_price,
               ROW_NUMBER() OVER (PARTITION BY pp.product_id ORDER BY pp.sort, pp.id) AS rn
        FROM PRODUCT_PRICE pp
    ) ranked
    WHERE ranked.rn = 1
) base ON base.product_id = p.id
WHERE p.is_deleted = 0
  AND p.original_price <> base.delivery_price
ORDER BY p.shop_id, p.id;

-- ============================================================
-- M3. B2를 적용하면 할인가가 새 정가를 넘게 되는 상품 (B2에서 제외, 사람이 할인가를 먼저 정리)
-- ============================================================
SELECT p.id, p.shop_id, p.original_price, p.discount_price, base.delivery_price AS base_delivery_price
FROM PRODUCT p
JOIN (
    SELECT product_id, delivery_price
    FROM (
        SELECT pp.product_id, pp.delivery_price,
               ROW_NUMBER() OVER (PARTITION BY pp.product_id ORDER BY pp.sort, pp.id) AS rn
        FROM PRODUCT_PRICE pp
    ) ranked
    WHERE ranked.rn = 1
) base ON base.product_id = p.id
WHERE p.is_deleted = 0
  AND p.discount_price IS NOT NULL
  AND p.discount_price > base.delivery_price;

-- ============================================================
-- B1. 가격 행이 없는 상품에 기본 가격 행 1개를 만든다 (배달가 = 현재 정가)
--     삭제된 상품도 포함한다. 주문 이력 조회가 가격 행을 찾을 수 있게 하려는 것이다.
-- ============================================================
INSERT INTO PRODUCT_PRICE (product_id, price_name, delivery_price, store_price, pickup_price, sort,
                           pickup_price_set_at, created_at, updated_at)
SELECT p.id, NULL, p.original_price, NULL, NULL, 0, NULL, NOW(), NOW()
FROM PRODUCT p
WHERE NOT EXISTS (SELECT 1 FROM PRODUCT_PRICE pp WHERE pp.product_id = p.id);

-- ============================================================
-- B2. 정가를 기본 가격 행 배달가로 맞춘다 ("가격 행이 원천" 규칙)
--     M2 결과를 보고 가격 행이 옳다고 판단한 경우에만 적용한다.
--     정가가 옳은 상품이 있으면 그 상품은 ceo 가격 PUT 또는 admin 상품 수정으로 개별 정리하고 아래 WHERE에서 제외한다.
--     M3 대상(할인가 > 새 정가)은 제외된다.
-- ============================================================
UPDATE PRODUCT p
JOIN (
    SELECT product_id, delivery_price
    FROM (
        SELECT pp.product_id, pp.delivery_price,
               ROW_NUMBER() OVER (PARTITION BY pp.product_id ORDER BY pp.sort, pp.id) AS rn
        FROM PRODUCT_PRICE pp
    ) ranked
    WHERE ranked.rn = 1
) base ON base.product_id = p.id
SET p.original_price = base.delivery_price,
    p.updated_at     = NOW()
WHERE p.original_price <> base.delivery_price
  AND (p.discount_price IS NULL OR p.discount_price <= base.delivery_price);

-- ============================================================
-- 적용 후 확인: M1은 0, M2는 M3 대상과 사람이 제외한 상품만 남아야 한다.
-- ============================================================
