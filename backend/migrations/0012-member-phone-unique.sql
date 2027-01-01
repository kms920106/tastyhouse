-- 탈퇴하지 않은 회원끼리 휴대폰 번호가 겹치지 않도록 DB가 강제한다
-- 종류: 스키마
-- 적용 시점: 1단계는 언제든, 2단계는 새 코드로 빌드한 web-api를 띄운 뒤.
--            2단계를 먼저 해도 정상 요청은 깨지지 않지만, 옛 코드에서는 중복 요청이 409가 아니라 500이 된다.
-- 실행: 위에서부터 한 단계씩 실행하고 결과를 확인한다. 운영 DB에서 파일을 통째로 실행하지 않는다.
--       결과에 휴대폰 번호(개인정보)가 나오므로 문서나 채팅에 옮겨 적지 않는다.
--
--   1단계: M1·M2 실측 → 중복이 있으면 정리
--   2단계: M1을 다시 확인 → D1 → D2 → 확인 V1~V3

-- ============================================================
-- 1단계
-- ============================================================

-- M1. 탈퇴하지 않은 회원이 2명 이상인 번호. 0건이면 정리를 건너뛴다.
SELECT phone_number, COUNT(*) AS member_count, GROUP_CONCAT(id ORDER BY id) AS member_ids
FROM MEMBER
WHERE member_status <> 'DELETED'
GROUP BY phone_number
HAVING COUNT(*) > 1;

-- M2. M1에 나온 회원을 나란히 본다. 어느 계정이 실제로 쓰이는지 판단하는 자료다.
SELECT m.id,
       m.member_status,
       m.created_at,
       (SELECT COUNT(*) FROM MEMBER_SOCIAL_ACCOUNT s WHERE s.member_id = m.id) AS social_count,
       (SELECT COUNT(*) FROM ORDERS o WHERE o.member_id = m.id)                AS order_count
FROM MEMBER m
JOIN (
    SELECT phone_number
    FROM MEMBER
    WHERE member_status <> 'DELETED'
    GROUP BY phone_number
    HAVING COUNT(*) > 1
) dup ON dup.phone_number = m.phone_number
WHERE m.member_status <> 'DELETED'
ORDER BY m.phone_number, m.id;

-- [운영] 자동 정리문은 없다. 번호의 실제 주인은 SQL로 알 수 없다.
--        본인 확인을 거쳐 한쪽의 번호를 정정하거나 탈퇴 처리한 뒤 M1이 0건인지 확인한다.

-- [로컬 전용] 아래 B0·B1은 개발 DB에서만 주석을 풀어 쓴다. 운영 DB에서 실행하지 않는다.

-- B0. B1이 새로 넣을 번호가 이미 쓰이는지 본다. 0건이어야 B1을 실행한다.
-- SELECT taken.id
-- FROM MEMBER m
-- JOIN MEMBER taken ON taken.phone_number = CONCAT('019', LPAD(m.id, 8, '0'));
--
-- 백업 (B1을 적용할 때만. 날짜를 바꿔 실행)
--   CREATE TABLE MEMBER_PHONE_BACKUP_YYYYMMDD AS SELECT id, phone_number FROM MEMBER;
--
-- B1. 번호마다 id가 가장 작은 회원만 번호를 유지하고, 나머지는 '019' + id로 바꾼다.
--     E2E 테스트 계정이 나머지에 들어가면 그 계정의 번호도 바뀐다(아이디·비밀번호 로그인에는 영향 없음).
-- UPDATE MEMBER m
-- JOIN (
--     SELECT phone_number, MIN(id) AS keep_id
--     FROM MEMBER
--     WHERE member_status <> 'DELETED'
--     GROUP BY phone_number
--     HAVING COUNT(*) > 1
-- ) dup ON dup.phone_number = m.phone_number
-- SET m.phone_number = CONCAT('019', LPAD(m.id, 8, '0')),
--     m.updated_at   = NOW()
-- WHERE m.member_status <> 'DELETED'
--   AND m.id <> dup.keep_id;

-- ============================================================
-- 2단계 (직전에 M1을 다시 실행해 0건인지 확인한다)
-- ============================================================

-- D1. 탈퇴하지 않았으면 1, 탈퇴했으면 NULL인 생성 컬럼
ALTER TABLE MEMBER
    ADD COLUMN active_flag TINYINT GENERATED ALWAYS AS (
        CASE WHEN member_status <> 'DELETED' THEN 1 ELSE NULL END
    ) VIRTUAL;

-- D2. 탈퇴하지 않은 회원끼리 번호 중복 금지.
--     중복이 남아 있으면 Duplicate entry(1062)로 실패하고 인덱스는 생기지 않는다. 정리한 뒤 D2만 다시 실행한다.
ALTER TABLE MEMBER
    ADD UNIQUE KEY uk_member_phone_number_active (phone_number, active_flag);

-- V1. active_flag와 uk_member_phone_number_active가 보인다
SHOW CREATE TABLE MEMBER;

-- V2. 0건이어야 한다
SELECT phone_number, COUNT(*)
FROM MEMBER
WHERE member_status <> 'DELETED'
GROUP BY phone_number
HAVING COUNT(*) > 1;

-- V3. 0건이어야 한다 (플래그가 회원 상태와 일치)
SELECT id
FROM MEMBER
WHERE (member_status <> 'DELETED') <> (active_flag IS NOT NULL);

-- ============================================================
-- 되돌리기 (데이터 손실 없음. 코드와 순서는 상관없다)
-- ============================================================
-- ALTER TABLE MEMBER DROP INDEX uk_member_phone_number_active;
-- ALTER TABLE MEMBER DROP COLUMN active_flag;
