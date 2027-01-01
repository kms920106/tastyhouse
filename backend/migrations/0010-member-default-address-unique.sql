-- 회원당 기본 배송지 1건을 DB가 강제한다
-- 종류: 스키마 + 데이터 보정
-- 적용 시점: 1단계는 언제든, 2단계는 새 코드로 빌드한 web-api를 띄운 뒤.
--            옛 코드는 옛 기본을 내리기 전에 새 기본을 올린다. 제약이 먼저 생기면 기본 배송지가 있는 회원의
--            기본 등록·변경이 항상 500으로 실패한다.
-- 실행: 위에서부터 한 단계씩 실행하고 결과를 확인한다. 운영 DB에서 파일을 통째로 실행하지 않는다.
--
--   1단계: M1·M2 실측 → 중복이 있으면 백업 후 B1
--   2단계: D1 → D2 → 확인 V1~V3

-- ============================================================
-- 1단계
-- ============================================================

-- M1. 기본 배송지가 2건 이상인 회원. 0건이면 B1을 건너뛴다.
SELECT member_id, COUNT(*) AS default_count, GROUP_CONCAT(id ORDER BY id) AS default_ids
FROM MEMBER_DELIVERY_ADDRESS
WHERE is_default = 1
GROUP BY member_id
HAVING COUNT(*) > 1;

-- M2. M1에 나온 회원의 기본 배송지를 나란히 본다.
SELECT a.member_id, a.id, a.created_at, a.updated_at
FROM MEMBER_DELIVERY_ADDRESS a
JOIN (
    SELECT member_id
    FROM MEMBER_DELIVERY_ADDRESS
    WHERE is_default = 1
    GROUP BY member_id
    HAVING COUNT(*) > 1
) dup ON dup.member_id = a.member_id
WHERE a.is_default = 1
ORDER BY a.member_id, a.id;

-- 백업 (B1을 적용할 때만. 날짜를 바꿔 실행. 주소는 개인정보라 id와 기본 여부만 남긴다)
--   CREATE TABLE MEMBER_DELIVERY_ADDRESS_BACKUP_YYYYMMDD AS
--   SELECT id, member_id, is_default, updated_at FROM MEMBER_DELIVERY_ADDRESS WHERE is_default = 1;

-- B1. 중복 해제: 주문서에서 지금 선택되는 주소(기본 중 id가 가장 작은 것)를 남긴다.
UPDATE MEMBER_DELIVERY_ADDRESS a
JOIN (
    SELECT member_id, MIN(id) AS keep_id
    FROM MEMBER_DELIVERY_ADDRESS
    WHERE is_default = 1
    GROUP BY member_id
    HAVING COUNT(*) > 1
) dup ON dup.member_id = a.member_id
SET a.is_default = 0,
    a.updated_at = NOW()
WHERE a.is_default = 1
  AND a.id <> dup.keep_id;

-- ============================================================
-- 2단계 (직전에 M1을 다시 실행해 0건인지 확인한다)
-- ============================================================

-- D1. 기본이면 1, 아니면 NULL인 생성 컬럼
ALTER TABLE MEMBER_DELIVERY_ADDRESS
    ADD COLUMN default_flag TINYINT GENERATED ALWAYS AS (
        CASE WHEN is_default = 1 THEN 1 ELSE NULL END
    ) VIRTUAL;

-- D2. 회원당 기본 1건. 기본이 2건인 회원이 남아 있으면 Duplicate entry(1062)로 실패하고 인덱스는 생기지 않는다.
--     그때는 1단계로 돌아가 정리한 뒤 D2만 다시 실행한다.
ALTER TABLE MEMBER_DELIVERY_ADDRESS
    ADD UNIQUE KEY uk_member_delivery_address_default (member_id, default_flag);

-- V1. 생성 컬럼과 UNIQUE가 보인다
SHOW CREATE TABLE MEMBER_DELIVERY_ADDRESS;

-- V2. 0건이어야 한다
SELECT member_id, COUNT(*)
FROM MEMBER_DELIVERY_ADDRESS
WHERE is_default = 1
GROUP BY member_id
HAVING COUNT(*) > 1;

-- V3. 0건이어야 한다 (플래그가 is_default와 일치)
SELECT id
FROM MEMBER_DELIVERY_ADDRESS
WHERE (is_default = 1) <> (default_flag IS NOT NULL);

-- ============================================================
-- 되돌리기 (코드를 옛 버전으로 되돌릴 때는 이 DDL을 먼저 적용한다)
-- ============================================================
-- ALTER TABLE MEMBER_DELIVERY_ADDRESS DROP INDEX uk_member_delivery_address_default;
-- ALTER TABLE MEMBER_DELIVERY_ADDRESS DROP COLUMN default_flag;
