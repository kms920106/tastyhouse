package com.tastyhouse.application.faq.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.faq.model.Faq;
import com.tastyhouse.domain.faq.vo.FaqId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface FaqLoadPort {

    Optional<Faq> findActiveById(FaqId faqId);

    default Faq loadActiveById(FaqId faqId) {
        return findActiveById(faqId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.FAQ_NOT_FOUND));
    }
}
