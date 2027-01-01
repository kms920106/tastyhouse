-- 예약 동시 중복 방지: RESERVATION에 "살아 있는 예약 1건" UNIQUE 추가
-- 종류: 스키마
-- 적용 시점: 1단계 조회가 0건일 때. 적용하지 않아도 부팅되지만 동시 중복 예약이 막히지 않는다.
-- 실행: 위에서부터 한 단계씩 실행하고 결과를 확인한다. 운영 DB에서 파일을 통째로 실행하지 않는다.
--
--   1단계  기존 중복 조회(읽기 전용). 0건이어야 3단계로 간다
--   2단계  0건이 아닐 때만 사람이 정리. 예시는 주석으로만 둔다
--   3단계  DDL 적용
--   4단계  적용 확인
--
-- "살아 있는 예약" = status가 PENDING·CONFIRMED·COMPLETED
--   (도메인 ReservationStatus.blockingStatuses()와 같은 목록. 둘 중 하나를 바꾸면 다른 쪽도 바꾼다)
-- CANCELED·REJECTED 행은 blocking_flag가 NULL이 되어 UNIQUE 대상에서 빠진다.
-- MySQL UNIQUE는 NULL끼리 충돌로 보지 않으므로, 취소·거절 행은 같은 날 몇 개든 공존할 수 있다.

-- ---------------------------------------------------------------------
-- 1단계. 기존 중복 조회 (읽기 전용)
-- ---------------------------------------------------------------------

-- 1-1) 같은 회원·가게·날짜에 살아 있는 예약이 2건 이상인 그룹
SELECT member_id,
       shop_id,
       reservation_date,
       COUNT(*)                                    AS blocking_count,
       GROUP_CONCAT(id ORDER BY id)                AS reservation_ids,
       GROUP_CONCAT(status ORDER BY id)            AS statuses
FROM RESERVATION
WHERE status IN ('PENDING', 'CONFIRMED', 'COMPLETED')
GROUP BY member_id, shop_id, reservation_date
HAVING COUNT(*) > 1
ORDER BY reservation_date, member_id, shop_id;

-- 1-2) 위 그룹에 속한 예약 행 상세 (정리 판단용)
SELECT r.id,
       r.member_id,
       r.shop_id,
       r.reservation_date,
       r.reservation_time,
       r.status,
       r.party_size,
       r.created_at
FROM RESERVATION r
JOIN (SELECT member_id, shop_id, reservation_date
      FROM RESERVATION
      WHERE status IN ('PENDING', 'CONFIRMED', 'COMPLETED')
      GROUP BY member_id, shop_id, reservation_date
      HAVING COUNT(*) > 1) d
  ON d.member_id = r.member_id
 AND d.shop_id = r.shop_id
 AND d.reservation_date = r.reservation_date
WHERE r.status IN ('PENDING', 'CONFIRMED', 'COMPLETED')
ORDER BY r.member_id, r.shop_id, r.reservation_date, r.id;


-- ---------------------------------------------------------------------
-- 2단계. 정리 (1단계 결과가 0건이면 건너뛴다)
--
-- 자동 정리는 하지 않는다. 아래는 "그룹마다 가장 먼저 만든 예약(id 최소)만 남기고
-- 나머지 PENDING·CONFIRMED 를 CANCELED 로 바꾸고, 그 예약이 차지하던 슬롯 자리를 반납"하는 예시다.
-- 회원·점주에게 알릴지, 어느 건을 남길지는 사람이 판단한 뒤 주석을 풀어 실행한다.
-- COMPLETED(방문 완료)끼리 겹친 경우는 이 예시로 정리하지 않는다 — 실제 방문 기록이므로 사람이 개별 판단한다.
-- ---------------------------------------------------------------------

-- START TRANSACTION;
--
-- CREATE TEMPORARY TABLE tmp_reservation_dup_losers AS
-- SELECT r.id, r.shop_id, r.reservation_date, r.reservation_time
-- FROM RESERVATION r
-- JOIN (SELECT member_id, shop_id, reservation_date, MIN(id) AS keep_id
--       FROM RESERVATION
--       WHERE status IN ('PENDING', 'CONFIRMED', 'COMPLETED')
--       GROUP BY member_id, shop_id, reservation_date
--       HAVING COUNT(*) > 1) d
--   ON d.member_id = r.member_id
--  AND d.shop_id = r.shop_id
--  AND d.reservation_date = r.reservation_date
-- WHERE r.status IN ('PENDING', 'CONFIRMED')
--   AND r.id <> d.keep_id;
--
-- UPDATE RESERVATION_SLOT s
-- JOIN (SELECT shop_id, reservation_date, reservation_time, COUNT(*) AS released
--       FROM tmp_reservation_dup_losers
--       GROUP BY shop_id, reservation_date, reservation_time) l
--   ON l.shop_id = s.shop_id
--  AND l.reservation_date = s.slot_date
--  AND l.reservation_time = s.slot_time
-- SET s.reserved_count = GREATEST(s.reserved_count - l.released, 0),
--     s.version = s.version + 1,
--     s.updated_at = NOW();
--
-- UPDATE RESERVATION r
-- JOIN tmp_reservation_dup_losers l ON l.id = r.id
-- SET r.status = 'CANCELED',
--     r.updated_at = NOW();
--
-- DROP TEMPORARY TABLE tmp_reservation_dup_losers;
--
-- COMMIT;
--
-- 정리 후 1-1 조회를 다시 실행해 0건인지 확인한다.


-- ---------------------------------------------------------------------
-- 3단계. DDL (1단계 결과가 0건일 때만 실행)
--
-- blocking_flag 는 JPA 엔티티에 매핑하지 않는다.
--   - Hibernate ddl-auto: validate 는 매핑된 컬럼만 검사하므로 부팅에 영향이 없다.
--   - 매핑하면 INSERT 대상에 들어가 MySQL 이 생성 컬럼 쓰기를 거부한다.
-- ---------------------------------------------------------------------

ALTER TABLE RESERVATION
    ADD COLUMN blocking_flag TINYINT GENERATED ALWAYS AS (
        CASE WHEN status IN ('PENDING', 'CONFIRMED', 'COMPLETED') THEN 1 ELSE NULL END
    ) VIRTUAL,
    ADD UNIQUE KEY uk_reservation_member_shop_date_blocking (member_id, shop_id, reservation_date, blocking_flag);


-- ---------------------------------------------------------------------
-- 4단계. 적용 확인
-- ---------------------------------------------------------------------

-- 4-1) 인덱스: 컬럼 4개(member_id, shop_id, reservation_date, blocking_flag), Non_unique = 0 이어야 한다
SHOW INDEX FROM RESERVATION WHERE Key_name = 'uk_reservation_member_shop_date_blocking';

-- 4-2) 생성 컬럼 정의: EXTRA 가 VIRTUAL GENERATED 여야 한다
SELECT COLUMN_NAME, COLUMN_TYPE, EXTRA, GENERATION_EXPRESSION
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'RESERVATION'
  AND COLUMN_NAME = 'blocking_flag';


-- ---------------------------------------------------------------------
-- (롤백) 되돌릴 때만 주석을 풀어 실행
-- ---------------------------------------------------------------------

-- ALTER TABLE RESERVATION
--     DROP INDEX uk_reservation_member_shop_date_blocking,
--     DROP COLUMN blocking_flag;
