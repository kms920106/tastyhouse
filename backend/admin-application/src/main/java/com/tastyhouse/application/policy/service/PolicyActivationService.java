package com.tastyhouse.application.policy.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.policy.event.PolicyActivatedEvent;
import com.tastyhouse.domain.policy.model.PolicyDocument;
import com.tastyhouse.domain.policy.model.PolicyType;
import com.tastyhouse.domain.policy.vo.PolicyDocumentId;
import com.tastyhouse.application.policy.port.out.write.PolicyDocumentLoadPort;
import com.tastyhouse.application.policy.port.out.write.PolicyDocumentSavePort;
import com.tastyhouse.application.shared.event.DomainEventPublisher;
import com.tastyhouse.application.shared.exception.AdminErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

@Service
class PolicyActivationService {

    private final PolicyDocumentLoadPort policyDocumentLoadPort;
    private final PolicyDocumentSavePort policyDocumentSavePort;
    private final DomainEventPublisher domainEventPublisher;

    public PolicyActivationService(
        PolicyDocumentLoadPort policyDocumentLoadPort,
        PolicyDocumentSavePort policyDocumentSavePort,
        DomainEventPublisher domainEventPublisher
    ) {
        this.policyDocumentLoadPort = policyDocumentLoadPort;
        this.policyDocumentSavePort = policyDocumentSavePort;
        this.domainEventPublisher = domainEventPublisher;
    }

    public void activate(PolicyDocumentId policyDocumentId) {
        PolicyType type = policyDocumentLoadPort.findTypeById(policyDocumentId)
            .orElseThrow(() -> new ResourceNotFoundException(AdminErrorCode.POLICY_NOT_FOUND));
        List<PolicyDocument> sameTypePolicies = policyDocumentLoadPort.findAllByTypeForUpdate(type);
        PolicyDocument newPolicy = sameTypePolicies.stream()
            .filter(policy -> policy.getPolicyDocumentId().equals(policyDocumentId))
            .findFirst()
            .orElseThrow(() -> new ResourceNotFoundException(AdminErrorCode.POLICY_NOT_FOUND));

        for (PolicyDocument current : sameTypePolicies) {
            if (current.isCurrent() && !current.getPolicyDocumentId().equals(policyDocumentId)) {
                current.deactivate();
                policyDocumentSavePort.save(current);
            }
        }

        newPolicy.activate();
        policyDocumentSavePort.save(newPolicy);

        domainEventPublisher.publish(new PolicyActivatedEvent(
            newPolicy.getPolicyDocumentId(),
            newPolicy.getType(),
            newPolicy.getVersion(),
            LocalDateTime.now()
        ));
    }
}
