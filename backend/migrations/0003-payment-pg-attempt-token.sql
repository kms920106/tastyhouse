-- PG 승인 시도 토큰 컬럼 추가. 토스 승인 요청의 Idempotency-Key를 만드는 씨앗 값이다.
-- 종류: 스키마
-- 적용 시점: 배포 전. 적용하지 않으면 ddl-auto: validate 때문에 web-api·admin-api·ceo-api·batch-module이 모두 부팅하지 못한다.
-- NULL 허용 컬럼이라 이 컬럼을 모르는 이전 버전 앱은 적용 뒤에도 그대로 동작한다.

ALTER TABLE PAYMENT
    ADD COLUMN pg_attempt_token VARCHAR(36) NULL COMMENT 'PG 승인 시도 토큰 (멱등키 생성용, NULL: 다음 시도에서 새로 발급)'
        AFTER reconcile_next_at;

-- 적용 확인 (1행이 나와야 한다)
SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'PAYMENT'
  AND COLUMN_NAME = 'pg_attempt_token';

-- 되돌리기 (코드를 이전 버전으로 되돌린 뒤에만 실행)
-- ALTER TABLE PAYMENT DROP COLUMN pg_attempt_token;
