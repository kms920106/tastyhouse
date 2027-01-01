-- 가게당 대표번호 1건을 DB가 강제한다
-- 종류: 스키마 + 데이터 보정
-- 적용 시점: 1단계는 언제든, 2단계는 새 코드로 빌드한 ceo-api·admin-api를 띄운 뒤.
--            옛 코드는 옛 대표를 내리기 전에 새 대표를 올릴 수 있다. 제약이 먼저 생기면 남은 번호가 있는
--            대표 삭제와 일부 대표 지정이 500으로 실패한다.
-- 실행: 위에서부터 한 단계씩 실행하고 결과를 확인한다. 운영 DB에서 파일을 통째로 실행하지 않는다.
--
--   1단계: M1·M2 실측 → 중복이 있으면 백업 후 B1·B2
--   2단계: D1 → D2 → 확인 V1~V3

-- ============================================================
-- 1단계
-- ============================================================

-- M1. 대표가 2건 이상인 가게. 0건이면 B1·B2를 건너뛴다.
SELECT p.shop_id, COUNT(*) AS primary_count, GROUP_CONCAT(p.id ORDER BY p.id) AS primary_ids
FROM SHOP_PHONE_NUMBER p
WHERE p.is_primary = 1
GROUP BY p.shop_id
HAVING COUNT(*) > 1;

-- M2. M1에 나온 가게에서 손님에게 보이는 번호(SHOP.phone_number)와 대표 행을 나란히 본다.
SELECT s.id AS shop_id, s.phone_number AS shop_phone, p.id AS primary_id, p.phone_number AS primary_phone
FROM SHOP_PHONE_NUMBER p
JOIN (
    SELECT shop_id
    FROM SHOP_PHONE_NUMBER
    WHERE is_primary = 1
    GROUP BY shop_id
    HAVING COUNT(*) > 1
) dup ON dup.shop_id = p.shop_id
LEFT JOIN SHOP s ON s.id = p.shop_id
WHERE p.is_primary = 1
ORDER BY p.shop_id, p.id;

-- 백업 (B1·B2를 적용할 때만. 날짜를 바꿔 실행)
--   CREATE TABLE SHOP_PHONE_NUMBER_BACKUP_YYYYMMDD AS SELECT * FROM SHOP_PHONE_NUMBER;
--   CREATE TABLE SHOP_PHONE_BACKUP_YYYYMMDD AS SELECT id, phone_number FROM SHOP;

-- B1. 중복 해제: 손님에게 보이는 번호와 같은 대표를 남기고, 같은 것이 없으면 id가 가장 작은 대표를 남긴다.
UPDATE SHOP_PHONE_NUMBER p
JOIN (
    SELECT d.shop_id,
           COALESCE(MIN(CASE WHEN d.phone_number = s.phone_number THEN d.id END), MIN(d.id)) AS keep_id
    FROM SHOP_PHONE_NUMBER d
    LEFT JOIN SHOP s ON s.id = d.shop_id
    WHERE d.is_primary = 1
    GROUP BY d.shop_id
    HAVING COUNT(*) > 1
) dup ON dup.shop_id = p.shop_id
SET p.is_primary = 0,
    p.updated_at = NOW()
WHERE p.is_primary = 1
  AND p.id <> dup.keep_id;

-- B2. 가게 번호를 남은 대표와 맞춘다. 목록의 대표가 원천이다(결정 0123).
--     중복과 무관하게 어긋나 있던 가게도 함께 맞춰지므로, 먼저 대상 행을 보고 실행한다.
SELECT s.id, s.phone_number AS shop_phone, p.phone_number AS primary_phone
FROM SHOP s
JOIN SHOP_PHONE_NUMBER p ON p.shop_id = s.id AND p.is_primary = 1
WHERE NOT (s.phone_number <=> p.phone_number);

UPDATE SHOP s
JOIN SHOP_PHONE_NUMBER p ON p.shop_id = s.id AND p.is_primary = 1
SET s.phone_number = p.phone_number,
    s.updated_at   = NOW()
WHERE NOT (s.phone_number <=> p.phone_number);

-- ============================================================
-- 2단계 (직전에 M1을 다시 실행해 0건인지 확인한다)
-- ============================================================

-- D1. 대표면 1, 아니면 NULL인 생성 컬럼
ALTER TABLE SHOP_PHONE_NUMBER
    ADD COLUMN primary_flag TINYINT GENERATED ALWAYS AS (
        CASE WHEN is_primary = 1 THEN 1 ELSE NULL END
    ) VIRTUAL;

-- D2. 가게당 대표 1건. 대표가 2건인 가게가 남아 있으면 Duplicate entry(1062)로 실패하고 인덱스는 생기지 않는다.
--     그때는 1단계로 돌아가 정리한 뒤 D2만 다시 실행한다.
ALTER TABLE SHOP_PHONE_NUMBER
    ADD UNIQUE KEY uk_shop_phone_number_primary (shop_id, primary_flag);

-- V1. 생성 컬럼과 UNIQUE가 보인다
SHOW CREATE TABLE SHOP_PHONE_NUMBER;

-- V2. 0건이어야 한다
SELECT shop_id, COUNT(*)
FROM SHOP_PHONE_NUMBER
WHERE is_primary = 1
GROUP BY shop_id
HAVING COUNT(*) > 1;

-- V3. 0건이어야 한다 (플래그가 is_primary와 일치)
SELECT id
FROM SHOP_PHONE_NUMBER
WHERE (is_primary = 1) <> (primary_flag IS NOT NULL);

-- ============================================================
-- 되돌리기 (코드를 옛 버전으로 되돌릴 때는 이 DDL을 먼저 적용한다)
-- ============================================================
-- ALTER TABLE SHOP_PHONE_NUMBER DROP INDEX uk_shop_phone_number_primary;
-- ALTER TABLE SHOP_PHONE_NUMBER DROP COLUMN primary_flag;
