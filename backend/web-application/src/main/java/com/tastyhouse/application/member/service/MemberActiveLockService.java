package com.tastyhouse.application.member.service;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.member.model.Member;
import com.tastyhouse.domain.member.model.MemberStatus;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.member.port.out.write.MemberLoadPort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shared.exception.WebErrorCode;

@Service
public class MemberActiveLockService {

    private final MemberLoadPort memberLoadPort;

    public MemberActiveLockService(MemberLoadPort memberLoadPort) {
        this.memberLoadPort = memberLoadPort;
    }

    public void lockActive(MemberId memberId) {
        Member member = memberLoadPort.findByIdForUpdate(memberId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.MEMBER_NOT_FOUND));
        if (member.getMemberStatus() == MemberStatus.DELETED) {
            throw new ApplicationException(WebErrorCode.PAYMENT_MEMBER_WITHDRAWN);
        }
    }
}
