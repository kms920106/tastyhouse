-- 가게 평점을 손님에게 보이는 리뷰의 평균으로 1회 보정
-- 종류: 데이터 보정
-- 적용 시점: 선택. 새 코드 배포 뒤 첫 04:30에 ShopRatingScheduler가 같은 일을 한다.
-- 실행: 위에서부터 한 단계씩 실행하고 결과를 확인한다. 운영 DB에서 파일을 통째로 실행하지 않는다.

-- ============================================================
-- M1. 저장된 평점과 계산값이 다른 가게 (NULL 포함 비교)
-- ============================================================
SELECT s.id, s.name, s.rating AS stored_rating, agg.expected
FROM SHOP s
LEFT JOIN (
    SELECT r.shop_id,
           ROUND(CAST(AVG(r.total_rating) AS DECIMAL(10,4)), 1) AS expected
    FROM REVIEW r
    WHERE r.is_hidden = 0 AND r.is_owner_only = 0
    GROUP BY r.shop_id
) agg ON agg.shop_id = s.id
WHERE NOT (s.rating <=> agg.expected)
ORDER BY s.id;

-- M1-요약: 어긋난 가게 수
SELECT COUNT(*) AS mismatched_shops
FROM SHOP s
LEFT JOIN (
    SELECT r.shop_id,
           ROUND(CAST(AVG(r.total_rating) AS DECIMAL(10,4)), 1) AS expected
    FROM REVIEW r
    WHERE r.is_hidden = 0 AND r.is_owner_only = 0
    GROUP BY r.shop_id
) agg ON agg.shop_id = s.id
WHERE NOT (s.rating <=> agg.expected);

-- ============================================================
-- B1. 모든 가게 평점을 계산값으로 맞춘다 (리뷰가 없으면 NULL)
--     운영에 의도적으로 넣은 평점이 있으면 먼저 백업한다:
--     CREATE TABLE SHOP_RATING_BACKUP_YYYYMMDD AS SELECT id, rating FROM SHOP;
-- ============================================================
UPDATE SHOP s
LEFT JOIN (
    SELECT r.shop_id,
           ROUND(CAST(AVG(r.total_rating) AS DECIMAL(10,4)), 1) AS expected
    FROM REVIEW r
    WHERE r.is_hidden = 0 AND r.is_owner_only = 0
    GROUP BY r.shop_id
) agg ON agg.shop_id = s.id
SET s.rating = agg.expected
WHERE NOT (s.rating <=> agg.expected);

-- 적용 후 확인: M1-요약이 0이어야 한다.
