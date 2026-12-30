package com.tastyhouse.application.policy.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.policy.model.PolicyDocument;
import com.tastyhouse.domain.policy.model.PolicyType;
import com.tastyhouse.domain.policy.vo.PolicyDocumentId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface PolicyDocumentLoadPort {

    Optional<PolicyDocument> findByIdForUpdate(PolicyDocumentId id);

    default PolicyDocument loadByIdForUpdate(PolicyDocumentId id) {
        return findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.POLICY_NOT_FOUND));
    }

    Optional<PolicyType> findTypeById(PolicyDocumentId id);

    default PolicyType loadTypeById(PolicyDocumentId id) {
        return findTypeById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.POLICY_NOT_FOUND));
    }

    List<PolicyDocument> findAllByTypeForUpdate(PolicyType type);
}
