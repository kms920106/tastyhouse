package com.tastyhouse.application.partnership.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.partnership.model.PartnershipRequest;
import com.tastyhouse.domain.partnership.vo.PartnershipRequestId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface PartnershipLoadPort {

    Optional<PartnershipRequest> findActiveById(PartnershipRequestId partnershipRequestId);

    default PartnershipRequest loadActiveById(PartnershipRequestId partnershipRequestId) {
        return findActiveById(partnershipRequestId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PARTNERSHIP_REQUEST_NOT_FOUND));
    }
}
