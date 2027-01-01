package com.tastyhouse.infrastructure.jpa.rank.persistence;

import java.sql.SQLException;
import java.util.Optional;

import com.querydsl.jpa.impl.JPAQueryFactory;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.DataException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import com.tastyhouse.domain.rank.model.RankPrize;
import com.tastyhouse.domain.rank.vo.RankPeriodId;
import com.tastyhouse.application.shared.port.out.UniqueConstraintConflictException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RankPrizePersistenceAdapterTest {

    private final RankPrizeJpaRepository rankPrizeJpaRepository = mock(RankPrizeJpaRepository.class);
    private final RankPrizePersistenceAdapter adapter =
        new RankPrizePersistenceAdapter(mock(JPAQueryFactory.class), rankPrizeJpaRepository);

    @Test
    @DisplayName("INSERT가 등수 제약을 위반하면 원인을 보존한 UniqueConstraintConflictException으로 번역한다")
    void translatesRankViolationOnInsert() {
        DataIntegrityViolationException violation = rankViolation();
        when(rankPrizeJpaRepository.save(any(RankPrizeJpaEntity.class))).thenThrow(violation);

        assertThatThrownBy(() -> adapter.saveImmediately(newPrize()))
            .isInstanceOf(UniqueConstraintConflictException.class)
            .hasCause(violation);
    }

    @Test
    @DisplayName("수정 UPDATE의 flush에서 드러난 등수 제약 위반도 UniqueConstraintConflictException으로 번역한다")
    void translatesRankViolationOnUpdateFlush() {
        DataIntegrityViolationException violation = rankViolation();
        when(rankPrizeJpaRepository.findById(1L))
            .thenReturn(Optional.of(RankPrizeJpaEntity.create(10L, 2, "태블릿", "브랜드", null, false)));
        doThrow(violation).when(rankPrizeJpaRepository).flush();

        RankPrize prize = RankPrize.reconstitute(
            1L, RankPeriodId.of(10L), 1, "태블릿", "브랜드", null, false, null, null);

        assertThatThrownBy(() -> adapter.saveImmediately(prize))
            .isInstanceOf(UniqueConstraintConflictException.class)
            .hasCause(violation);
    }

    @Test
    @DisplayName("이름 길이 초과처럼 등수 제약이 아닌 위반은 번역하지 않고 원래 예외를 그대로 던진다")
    void rethrowsOtherViolation() {
        DataIntegrityViolationException violation =
            new DataIntegrityViolationException("길이 초과", new DataException("길이 초과", new SQLException()));
        when(rankPrizeJpaRepository.save(any(RankPrizeJpaEntity.class))).thenThrow(violation);

        assertThatThrownBy(() -> adapter.saveImmediately(newPrize())).isSameAs(violation);
    }

    private static RankPrize newPrize() {
        return RankPrize.of(RankPeriodId.of(10L), 1, "노트북", "브랜드", null);
    }

    private static DataIntegrityViolationException rankViolation() {
        return new DataIntegrityViolationException(
            "무결성 위반",
            new ConstraintViolationException("무결성 위반", new SQLException(), "RANK_PRIZE.uk_rank_prize_rank_active"));
    }
}
