package com.tastyhouse.application.faq.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.faq.model.FaqCategory;
import com.tastyhouse.domain.faq.vo.FaqCategoryId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface FaqCategoryLoadPort {

    Optional<FaqCategory> findActiveById(FaqCategoryId faqCategoryId);

    default FaqCategory loadActiveById(FaqCategoryId faqCategoryId) {
        return findActiveById(faqCategoryId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.FAQ_CATEGORY_NOT_FOUND));
    }

    boolean existsActiveItemsByCategoryId(FaqCategoryId faqCategoryId);
}
