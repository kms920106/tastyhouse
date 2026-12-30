package com.tastyhouse.application.partnership.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.partnership.model.PartnershipRequest;
import com.tastyhouse.domain.partnership.vo.PartnershipRequestId;
import com.tastyhouse.application.partnership.port.in.PartnershipDeleteCommand;
import com.tastyhouse.application.partnership.port.in.PartnershipDeleteUseCase;
import com.tastyhouse.application.partnership.port.out.write.PartnershipLoadPort;
import com.tastyhouse.application.partnership.port.out.write.PartnershipSavePort;

@Service
@Transactional
class PartnershipDeleteService implements PartnershipDeleteUseCase {

    private final PartnershipLoadPort partnershipLoadPort;
    private final PartnershipSavePort partnershipSavePort;

    public PartnershipDeleteService(PartnershipLoadPort partnershipLoadPort, PartnershipSavePort partnershipSavePort) {
        this.partnershipLoadPort = partnershipLoadPort;
        this.partnershipSavePort = partnershipSavePort;
    }

    @Override
    public void deletePartnershipRequest(PartnershipDeleteCommand command) {
        PartnershipRequestId partnershipRequestId = PartnershipRequestId.of(command.partnershipRequestId());
        PartnershipRequest partnershipRequest = partnershipLoadPort.loadActiveById(partnershipRequestId);

        partnershipRequest.delete();
        partnershipSavePort.save(partnershipRequest);
    }
}
