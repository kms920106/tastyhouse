package com.tastyhouse.application.coupon.service;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.coupon.model.MemberCoupon;
import com.tastyhouse.domain.coupon.vo.CouponId;
import com.tastyhouse.domain.coupon.vo.MemberCouponId;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.coupon.port.out.write.CouponLoadPort;
import com.tastyhouse.application.coupon.port.out.write.MemberCouponLoadPort;
import com.tastyhouse.application.coupon.port.out.write.MemberCouponSavePort;
import com.tastyhouse.application.shared.event.DomainEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CouponIssueServiceTest {

    private static final MemberCouponId MEMBER_COUPON_ID = MemberCouponId.of(31L);

    private final MemberCouponLoadPort memberCouponLoadPort = mock(MemberCouponLoadPort.class);
    private final MemberCouponSavePort memberCouponSavePort = mock(MemberCouponSavePort.class);

    private final CouponIssueService service = new CouponIssueService(
        mock(CouponLoadPort.class),
        memberCouponLoadPort,
        memberCouponSavePort,
        mock(DomainEventPublisher.class)
    );

    @Test
    @DisplayName("사용한 쿠폰을 복원하면 미사용 상태로 저장한다")
    void restoreCoupon_restoresUsedCoupon() {
        MemberCoupon used = memberCoupon(true);
        when(memberCouponLoadPort.findById(MEMBER_COUPON_ID)).thenReturn(Optional.of(used));

        service.restoreCoupon(MEMBER_COUPON_ID);

        verify(memberCouponSavePort).save(used);
        assertThat(used.isUsed()).isFalse();
        assertThat(used.getUsedAt()).isNull();
    }

    @Test
    @DisplayName("이미 미사용인 쿠폰은 저장하지 않고 건너뛴다")
    void restoreCoupon_skipsUnusedCoupon() {
        when(memberCouponLoadPort.findById(MEMBER_COUPON_ID)).thenReturn(Optional.of(memberCoupon(false)));

        service.restoreCoupon(MEMBER_COUPON_ID);

        verify(memberCouponSavePort, never()).save(any());
    }

    @Test
    @DisplayName("쿠폰이 없으면 예외 없이 건너뛴다")
    void restoreCoupon_skipsMissingCoupon() {
        when(memberCouponLoadPort.findById(MEMBER_COUPON_ID)).thenReturn(Optional.empty());

        service.restoreCoupon(MEMBER_COUPON_ID);

        verify(memberCouponSavePort, never()).save(any());
    }

    private static MemberCoupon memberCoupon(boolean used) {
        return MemberCoupon.reconstitute(
            MEMBER_COUPON_ID.value(),
            MemberId.of(7L),
            CouponId.of(3L),
            used,
            used ? LocalDateTime.now().minusHours(2) : null,
            LocalDateTime.now().plusDays(7)
        );
    }
}
