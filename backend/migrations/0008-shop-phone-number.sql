-- 가게 대표 전화번호를 전화번호 목록과 맞추는 데이터 보정
-- 종류: 데이터 보정
-- 적용 시점: 0009보다 먼저.
-- 실행: 위에서부터 한 단계씩 실행하고 결과를 확인한다. 운영 DB에서 파일을 통째로 실행하지 않는다.
--       M1~M4 결과를 확인한 뒤 B1~B4를 이 순서대로 적용한다.
-- 적용 전 백업:
--   CREATE TABLE SHOP_PHONE_BACKUP_YYYYMMDD AS SELECT id, phone_number FROM SHOP;
--   CREATE TABLE SHOP_PHONE_NUMBER_BACKUP_YYYYMMDD AS SELECT * FROM SHOP_PHONE_NUMBER;
-- MySQL은 UPDATE 대상 테이블을 같은 문장의 서브쿼리에서 직접 읽을 수 없다(오류 1093). 그래서 파생 테이블 JOIN을 쓴다.

-- ============================================================
-- M1. 목록은 비었는데 가게 번호가 있는 가게 (B3 대상)
-- ============================================================
SELECT s.id, s.phone_number
FROM SHOP s
WHERE s.phone_number IS NOT NULL AND TRIM(s.phone_number) <> ''
  AND NOT EXISTS (SELECT 1 FROM SHOP_PHONE_NUMBER p WHERE p.shop_id = s.id);

-- ============================================================
-- M2. 가게 번호와 목록 대표가 다른 가게 (B4가 목록 대표로 덮음: 사람이 어느 쪽이 맞는지 본다)
-- ============================================================
SELECT s.id, s.phone_number AS shop_phone, p.id AS primary_id, p.phone_number AS primary_phone
FROM SHOP s
JOIN SHOP_PHONE_NUMBER p ON p.shop_id = s.id AND p.is_primary = 1
WHERE NOT (s.phone_number <=> p.phone_number)
ORDER BY s.id;

-- ============================================================
-- M3. 대표가 2건 이상인 가게 (B1 대상)
-- ============================================================
SELECT p.shop_id, COUNT(*) AS primary_count, GROUP_CONCAT(p.id ORDER BY p.id) AS primary_ids
FROM SHOP_PHONE_NUMBER p
WHERE p.is_primary = 1
GROUP BY p.shop_id
HAVING COUNT(*) > 1;

-- ============================================================
-- M4. 행은 있는데 대표가 없는 가게 (B2 대상)
-- ============================================================
SELECT p.shop_id, COUNT(*) AS rows_count
FROM SHOP_PHONE_NUMBER p
GROUP BY p.shop_id
HAVING SUM(p.is_primary) = 0;

-- ============================================================
-- B1. 대표 중복 해제: 가게마다 id가 가장 작은 대표만 남긴다
-- ============================================================
UPDATE SHOP_PHONE_NUMBER p
JOIN (
    SELECT shop_id, MIN(id) AS keep_id
    FROM SHOP_PHONE_NUMBER
    WHERE is_primary = 1
    GROUP BY shop_id
    HAVING COUNT(*) > 1
) dup ON dup.shop_id = p.shop_id
SET p.is_primary = 0,
    p.updated_at = NOW()
WHERE p.is_primary = 1
  AND p.id <> dup.keep_id;

-- ============================================================
-- B2. 대표 부재: 가게마다 id가 가장 작은 행을 대표로 (ceo 승계 규칙과 같음)
-- ============================================================
UPDATE SHOP_PHONE_NUMBER p
JOIN (
    SELECT shop_id, MIN(id) AS first_id
    FROM SHOP_PHONE_NUMBER
    GROUP BY shop_id
    HAVING SUM(is_primary) = 0
) nop ON nop.first_id = p.id
SET p.is_primary = 1,
    p.updated_at = NOW();

-- ============================================================
-- B3. 목록이 빈 가게: 가게 번호로 대표 행을 만든다 ("가게 번호 우선")
-- ============================================================
INSERT INTO SHOP_PHONE_NUMBER (shop_id, phone_number, is_primary, is_virtual, created_at, updated_at)
SELECT s.id, TRIM(s.phone_number), 1, 0, NOW(), NOW()
FROM SHOP s
WHERE s.phone_number IS NOT NULL AND TRIM(s.phone_number) <> ''
  AND NOT EXISTS (SELECT 1 FROM SHOP_PHONE_NUMBER p WHERE p.shop_id = s.id);

-- ============================================================
-- B4. 가게 번호를 목록 대표로 맞춘다 ("목록 우선")
--     M2에서 가게 번호가 맞다고 판단한 가게는 먼저 ceo 대표 지정 API나 admin 가게 수정으로 정리하고 여기서 제외한다.
--     목록이 빈 가게(B3 뒤에도 남은 = 가게 번호도 비어 있던 가게)는 가게 번호를 NULL로 맞춘다.
-- ============================================================
UPDATE SHOP s
JOIN SHOP_PHONE_NUMBER p ON p.shop_id = s.id AND p.is_primary = 1
SET s.phone_number = p.phone_number,
    s.updated_at   = NOW()
WHERE NOT (s.phone_number <=> p.phone_number);

UPDATE SHOP s
SET s.phone_number = NULL,
    s.updated_at   = NOW()
WHERE s.phone_number IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM SHOP_PHONE_NUMBER p WHERE p.shop_id = s.id);

-- ============================================================
-- 적용 후 확인: M1~M4가 모두 0건이어야 한다.
-- 이력(SHOP_CHANGE_HISTORY)은 남기지 않는다. 데이터 보정이지 가게의 변경이 아니기 때문이다.
-- ============================================================
