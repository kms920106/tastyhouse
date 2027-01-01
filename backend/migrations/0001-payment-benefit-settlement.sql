-- 결제 혜택 정산 마커 테이블 추가
-- 종류: 스키마
-- 적용 시점: 배포 전. 적용하지 않으면 ddl-auto: validate 때문에 web-api·admin-api·ceo-api·batch-module이 모두 부팅하지 못한다.

CREATE TABLE PAYMENT_BENEFIT_SETTLEMENT
(
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,         -- 정산 ID (PK)
    payment_id          BIGINT      NOT NULL,                      -- 결제 ID (PAYMENT.id 참조)
    settlement_type     VARCHAR(30) NOT NULL,                      -- 정산 유형 (ON_SITE_EARN: 현장 결제 적립, CANCELLATION: 결제 취소 환급·회수·쿠폰 복원)
    status              VARCHAR(20) NOT NULL,                      -- 정산 상태 (PENDING, COMPLETED, VOIDED)
    member_id           BIGINT      NOT NULL,                      -- 스냅샷: 혜택을 받을 주문자 회원 ID
    member_coupon_id    BIGINT,                                    -- 스냅샷: 복원할 회원 쿠폰 ID (CANCELLATION만)
    used_point          INT         NOT NULL DEFAULT 0,            -- 스냅샷: 환급할 사용 포인트 (CANCELLATION만)
    earned_point        INT         NOT NULL DEFAULT 0,            -- 스냅샷: 적립할(ON_SITE_EARN) / 회수할(CANCELLATION) 포인트
    settled_at          DATETIME,                                  -- 완료·무효 처리 일시
    retry_attempt_count INT         NOT NULL DEFAULT 0,            -- batch 재처리 시도 횟수
    retry_next_at       DATETIME,                                  -- 다음 batch 재처리 가능 일시 (NULL: 즉시 대상)
    created_at          DATETIME    NOT NULL,                      -- 생성 일시
    updated_at          DATETIME    NOT NULL,                      -- 수정 일시
    UNIQUE KEY uk_payment_benefit_settlement_payment_type (payment_id, settlement_type), -- 같은 결제·유형 정산 행은 1건
    INDEX idx_payment_benefit_settlement_status_created_at (status, created_at)          -- 인덱스: batch 재처리 대상 조회
);
