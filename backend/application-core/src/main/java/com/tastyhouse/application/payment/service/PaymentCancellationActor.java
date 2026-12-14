package com.tastyhouse.application.payment.service;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;

record PaymentCancellationActor(MemberId memberId) {

    static PaymentCancellationActor member(MemberId memberId) {
        if (memberId == null) {
            throw new ApplicationException(ApplicationErrorCode.INVALID_INPUT);
        }
        return new PaymentCancellationActor(memberId);
    }

    static PaymentCancellationActor admin() {
        return new PaymentCancellationActor(null);
    }

    boolean requiresOwnership() {
        return memberId != null;
    }
}
