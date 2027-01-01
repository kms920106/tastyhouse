-- 동시 결제 취소의 PG 취소 차례 선점 리스 컬럼 추가
-- 종류: 스키마
-- 적용 시점: 배포 전. 0003 다음에 적용한다(AFTER pg_attempt_token).
--            적용하지 않으면 ddl-auto: validate 때문에 web-api·admin-api·ceo-api·batch-module이 모두 부팅하지 못한다.

ALTER TABLE PAYMENT
    ADD COLUMN cancel_claimed_until DATETIME NULL AFTER pg_attempt_token;

-- 적용 확인
-- SELECT column_name, data_type, is_nullable
--   FROM information_schema.columns
--  WHERE table_schema = DATABASE() AND table_name = 'PAYMENT' AND column_name = 'cancel_claimed_until';

-- 되돌리기(필요 시)
-- ALTER TABLE PAYMENT DROP COLUMN cancel_claimed_until;
