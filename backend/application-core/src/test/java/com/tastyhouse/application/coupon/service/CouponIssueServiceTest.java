package com.tastyhouse.application.coupon.service;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.coupon.model.Coupon;
import com.tastyhouse.domain.coupon.model.CouponUseResult;
import com.tastyhouse.domain.coupon.model.DiscountType;
import com.tastyhouse.domain.coupon.model.MemberCoupon;
import com.tastyhouse.domain.coupon.vo.CouponId;
import com.tastyhouse.domain.coupon.vo.MemberCouponId;
import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.exception.DomainException;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.coupon.port.out.write.CouponLoadPort;
import com.tastyhouse.application.coupon.port.out.write.MemberCouponLoadPort;
import com.tastyhouse.application.coupon.port.out.write.MemberCouponSavePort;
import com.tastyhouse.application.shared.event.DomainEventPublisher;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shared.port.out.UniqueConstraintConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CouponIssueServiceTest {

    private static final MemberCouponId MEMBER_COUPON_ID = MemberCouponId.of(31L);

    private static final MemberId OWNER_ID = MemberId.of(7L);
    private static final CouponId COUPON_ID = CouponId.of(3L);

    private final CouponLoadPort couponLoadPort = mock(CouponLoadPort.class);
    private final MemberCouponLoadPort memberCouponLoadPort = mock(MemberCouponLoadPort.class);
    private final MemberCouponSavePort memberCouponSavePort = mock(MemberCouponSavePort.class);
    private final DomainEventPublisher domainEventPublisher = mock(DomainEventPublisher.class);

    private final CouponIssueService service = new CouponIssueService(
        couponLoadPort,
        memberCouponLoadPort,
        memberCouponSavePort,
        domainEventPublisher
    );

    @Test
    @DisplayName("동시 발급에서 진 요청의 유니크 제약 충돌은 COUPON_ALREADY_ISSUED로 번역되고 발급 이벤트를 발행하지 않는다")
    void issueCoupon_translatesUniqueConflictToAlreadyIssued() {
        when(couponLoadPort.findActiveById(COUPON_ID)).thenReturn(Optional.of(amountCoupon()));
        when(memberCouponLoadPort.existsByMemberIdAndCouponId(OWNER_ID, COUPON_ID)).thenReturn(false);
        when(memberCouponSavePort.save(any()))
            .thenThrow(new UniqueConstraintConflictException("uk_member_coupon", new RuntimeException()));

        assertThatThrownBy(() -> service.issueCoupon(OWNER_ID, COUPON_ID))
            .isInstanceOf(ApplicationException.class)
            .hasFieldOrPropertyWithValue("errorCode", ApplicationErrorCode.COUPON_ALREADY_ISSUED);
        verify(domainEventPublisher, never()).publish(any());
    }

    @Test
    @DisplayName("쿠폰 사용은 회원 쿠폰을 잠금 조회로 읽어 사용 처리하고 할인액을 돌려준다")
    void useCoupon_loadsMemberCouponWithLock() {
        MemberCoupon unused = memberCoupon(false);
        when(memberCouponLoadPort.findByIdForUpdate(MEMBER_COUPON_ID)).thenReturn(Optional.of(unused));
        when(couponLoadPort.findByIdIncludingDeleted(COUPON_ID)).thenReturn(Optional.of(amountCoupon()));

        CouponUseResult result = service.useCoupon(MEMBER_COUPON_ID, OWNER_ID, 20000);

        assertThat(result.couponDiscountAmount()).isEqualTo(1000);
        assertThat(unused.isUsed()).isTrue();
        verify(memberCouponLoadPort).findByIdForUpdate(MEMBER_COUPON_ID);
        verify(memberCouponSavePort).save(unused);
    }

    @Test
    @DisplayName("잠금 조회가 이미 사용된 최신 상태를 돌려주면 COUPON_NOT_AVAILABLE로 거절하고 저장하지 않는다")
    void useCoupon_rejectsCouponAlreadyUsedByConcurrentOrder() {
        when(memberCouponLoadPort.findByIdForUpdate(MEMBER_COUPON_ID)).thenReturn(Optional.of(memberCoupon(true)));
        when(couponLoadPort.findByIdIncludingDeleted(COUPON_ID)).thenReturn(Optional.of(amountCoupon()));

        assertThatThrownBy(() -> service.useCoupon(MEMBER_COUPON_ID, OWNER_ID, 20000))
            .isInstanceOf(DomainException.class)
            .hasFieldOrPropertyWithValue("errorCode", DomainErrorCode.COUPON_NOT_AVAILABLE);
        verify(memberCouponSavePort, never()).save(any());
    }

    @Test
    @DisplayName("사용 기간 시작 전 원장의 쿠폰은 COUPON_NOT_YET_USABLE로 거절하고 저장하지 않는다")
    void useCoupon_rejectsCouponBeforeUseStart() {
        MemberCoupon unused = memberCoupon(false);
        when(memberCouponLoadPort.findByIdForUpdate(MEMBER_COUPON_ID)).thenReturn(Optional.of(unused));
        when(couponLoadPort.findByIdIncludingDeleted(COUPON_ID)).thenReturn(Optional.of(notYetStartedCoupon()));

        assertThatThrownBy(() -> service.useCoupon(MEMBER_COUPON_ID, OWNER_ID, 20000))
            .isInstanceOf(DomainException.class)
            .hasFieldOrPropertyWithValue("errorCode", DomainErrorCode.COUPON_NOT_YET_USABLE);
        assertThat(unused.isUsed()).isFalse();
        verify(memberCouponSavePort, never()).save(any());
    }

    @Test
    @DisplayName("삭제된 원장의 쿠폰은 COUPON_NOT_AVAILABLE로 거절하고 저장하지 않는다")
    void useCoupon_rejectsCouponOfDeletedLedger() {
        MemberCoupon unused = memberCoupon(false);
        when(memberCouponLoadPort.findByIdForUpdate(MEMBER_COUPON_ID)).thenReturn(Optional.of(unused));
        when(couponLoadPort.findByIdIncludingDeleted(COUPON_ID)).thenReturn(Optional.of(deletedCoupon()));

        assertThatThrownBy(() -> service.useCoupon(MEMBER_COUPON_ID, OWNER_ID, 20000))
            .isInstanceOf(DomainException.class)
            .hasFieldOrPropertyWithValue("errorCode", DomainErrorCode.COUPON_NOT_AVAILABLE);
        assertThat(unused.isUsed()).isFalse();
        verify(memberCouponSavePort, never()).save(any());
    }

    @Test
    @DisplayName("원장 행이 없으면 COUPON_INFO_NOT_FOUND로 거절하고 저장하지 않는다")
    void useCoupon_rejectsWhenLedgerMissing() {
        when(memberCouponLoadPort.findByIdForUpdate(MEMBER_COUPON_ID)).thenReturn(Optional.of(memberCoupon(false)));
        when(couponLoadPort.findByIdIncludingDeleted(COUPON_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.useCoupon(MEMBER_COUPON_ID, OWNER_ID, 20000))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasFieldOrPropertyWithValue("errorCode", ApplicationErrorCode.COUPON_INFO_NOT_FOUND);
        verify(memberCouponSavePort, never()).save(any());
    }

    @Test
    @DisplayName("쿠폰 복원은 회원 쿠폰을 잠금 조회로 읽는다")
    void restoreCoupon_loadsMemberCouponWithLock() {
        when(memberCouponLoadPort.findByIdForUpdate(MEMBER_COUPON_ID)).thenReturn(Optional.of(memberCoupon(true)));

        service.restoreCoupon(MEMBER_COUPON_ID);

        verify(memberCouponLoadPort).findByIdForUpdate(MEMBER_COUPON_ID);
    }

    @Test
    @DisplayName("사용한 쿠폰을 복원하면 미사용 상태로 저장한다")
    void restoreCoupon_restoresUsedCoupon() {
        MemberCoupon used = memberCoupon(true);
        when(memberCouponLoadPort.findByIdForUpdate(MEMBER_COUPON_ID)).thenReturn(Optional.of(used));

        service.restoreCoupon(MEMBER_COUPON_ID);

        verify(memberCouponSavePort).save(used);
        assertThat(used.isUsed()).isFalse();
        assertThat(used.getUsedAt()).isNull();
    }

    @Test
    @DisplayName("이미 미사용인 쿠폰은 저장하지 않고 건너뛴다")
    void restoreCoupon_skipsUnusedCoupon() {
        when(memberCouponLoadPort.findByIdForUpdate(MEMBER_COUPON_ID)).thenReturn(Optional.of(memberCoupon(false)));

        service.restoreCoupon(MEMBER_COUPON_ID);

        verify(memberCouponSavePort, never()).save(any());
    }

    @Test
    @DisplayName("쿠폰이 없으면 예외 없이 건너뛴다")
    void restoreCoupon_skipsMissingCoupon() {
        when(memberCouponLoadPort.findByIdForUpdate(MEMBER_COUPON_ID)).thenReturn(Optional.empty());

        service.restoreCoupon(MEMBER_COUPON_ID);

        verify(memberCouponSavePort, never()).save(any());
    }

    private static MemberCoupon memberCoupon(boolean used) {
        return MemberCoupon.reconstitute(
            MEMBER_COUPON_ID.value(),
            OWNER_ID,
            COUPON_ID,
            used,
            used ? LocalDateTime.now().minusHours(2) : null,
            LocalDateTime.now().plusDays(7)
        );
    }

    private static Coupon amountCoupon() {
        return amountCoupon(LocalDateTime.now().minusDays(1), false);
    }

    private static Coupon notYetStartedCoupon() {
        return amountCoupon(LocalDateTime.now().plusDays(1), false);
    }

    private static Coupon deletedCoupon() {
        return amountCoupon(LocalDateTime.now().minusDays(1), true);
    }

    private static Coupon amountCoupon(LocalDateTime useStartAt, boolean deleted) {
        return Coupon.reconstitute(
            COUPON_ID.value(), "정액쿠폰", "설명", DiscountType.AMOUNT, 1000, null, 0, null,
            LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(1),
            useStartAt, LocalDateTime.now().plusDays(7),
            true, deleted, LocalDateTime.now(), LocalDateTime.now()
        );
    }
}
