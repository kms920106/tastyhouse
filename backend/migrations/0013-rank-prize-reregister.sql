-- 삭제한 등수에 경품을 다시 등록할 수 있게 UNIQUE를 바꾼다
-- 종류: 스키마
-- 적용 시점: 새 코드 배포와 순서 상관없음. 적용해야 재등록이 풀린다.
-- 실행: 위에서부터 한 단계씩 실행하고 결과를 확인한다. 운영 DB에서 파일을 통째로 실행하지 않는다.
--       D1 → D2 → D3 → V1·V2
-- 옛 UNIQUE가 더 엄격해서 새 UNIQUE를 위반하는 데이터는 있을 수 없다. 정리할 데이터가 없다.

-- D1. 삭제되지 않았으면 1, 삭제됐으면 NULL인 생성 컬럼
ALTER TABLE RANK_PRIZE
    ADD COLUMN active_flag TINYINT GENERATED ALWAYS AS (
        CASE WHEN is_deleted = 0 THEN 1 ELSE NULL END
    ) VIRTUAL;

-- D2. 삭제되지 않은 경품끼리만 등수 중복 금지 (옛 UNIQUE를 지우기 전에 만들어 보호가 끊기지 않게 한다)
ALTER TABLE RANK_PRIZE
    ADD UNIQUE KEY uk_rank_prize_rank_active (rank_id, prize_rank, active_flag);

-- D3. 삭제된 행까지 세던 옛 UNIQUE 제거
ALTER TABLE RANK_PRIZE
    DROP INDEX uk_rank_prize_rank;

-- V1. active_flag와 uk_rank_prize_rank_active가 보이고 uk_rank_prize_rank는 없다
SHOW CREATE TABLE RANK_PRIZE;

-- V2. 0건이어야 한다 (플래그가 삭제 여부와 일치)
SELECT id
FROM RANK_PRIZE
WHERE (is_deleted = 0) <> (active_flag IS NOT NULL);

-- ============================================================
-- 되돌리기
-- ============================================================
-- 먼저 아래 조회가 0건인지 본다. 적용 뒤 재등록한 등수가 있으면 옛 UNIQUE를 되살릴 수 없다.
--   SELECT rank_id, prize_rank, COUNT(*) FROM RANK_PRIZE GROUP BY rank_id, prize_rank HAVING COUNT(*) > 1;
-- ALTER TABLE RANK_PRIZE ADD UNIQUE KEY uk_rank_prize_rank (rank_id, prize_rank);
-- ALTER TABLE RANK_PRIZE DROP INDEX uk_rank_prize_rank_active;
-- ALTER TABLE RANK_PRIZE DROP COLUMN active_flag;
