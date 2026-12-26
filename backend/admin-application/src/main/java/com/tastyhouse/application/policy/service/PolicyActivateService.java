package com.tastyhouse.application.policy.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.policy.vo.PolicyDocumentId;
import com.tastyhouse.application.policy.port.in.PolicyActivateCommand;
import com.tastyhouse.application.policy.port.in.PolicyActivateUseCase;

@Service
@Transactional
class PolicyActivateService implements PolicyActivateUseCase {

    private final PolicyActivationService policyActivationService;

    public PolicyActivateService(PolicyActivationService policyActivationService) {
        this.policyActivationService = policyActivationService;
    }

    @Override
    public void activateCurrentPolicy(PolicyActivateCommand command) {
        policyActivationService.activate(PolicyDocumentId.of(command.policyDocumentId()));
    }
}
