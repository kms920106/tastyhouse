-- 인증번호 무차별 대입 차단: 인증 건별 실패 횟수 컬럼 추가
-- 종류: 스키마
-- 적용 시점: 배포 전. 적용하지 않으면 ddl-auto: validate가 "missing column [failed_attempt_count]"로
--            web-api·admin-api·ceo-api·batch-module의 부팅을 모두 거부한다.
-- 기존 행은 DEFAULT 0으로 채워지므로 데이터 보정은 필요 없다.

ALTER TABLE SMS_VERIFICATION
    ADD COLUMN failed_attempt_count INT NOT NULL DEFAULT 0 AFTER verified_at;

ALTER TABLE MAIL_VERIFICATION
    ADD COLUMN failed_attempt_count INT NOT NULL DEFAULT 0 AFTER verified_at;

-- 확인
-- SELECT table_name, column_name, data_type, is_nullable, column_default
--   FROM information_schema.columns
--  WHERE table_schema = DATABASE()
--    AND table_name IN ('SMS_VERIFICATION', 'MAIL_VERIFICATION')
--    AND column_name = 'failed_attempt_count';
