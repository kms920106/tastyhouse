package com.tastyhouse.application.ceo.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.ceo.model.CeoReplyPhrase;
import com.tastyhouse.domain.ceo.vo.CeoId;
import com.tastyhouse.domain.ceo.vo.CeoReplyPhraseId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface CeoReplyPhraseLoadPort {

    Optional<CeoReplyPhrase> findById(CeoReplyPhraseId ceoReplyPhraseId);

    default CeoReplyPhrase loadById(CeoReplyPhraseId ceoReplyPhraseId) {
        return findById(ceoReplyPhraseId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.CEO_REPLY_PHRASE_NOT_FOUND));
    }

    long countByCeoId(CeoId ceoId);
}
