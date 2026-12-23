package com.tastyhouse.domain.product.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ReleaseTargetTest {

    @Test
    @DisplayName("SOLD_OUT·ALL은 품절을 해제한다")
    void releasesSoldOut_trueForSoldOutAndAll() {
        assertThat(ReleaseTarget.SOLD_OUT.releasesSoldOut()).isTrue();
        assertThat(ReleaseTarget.ALL.releasesSoldOut()).isTrue();
        assertThat(ReleaseTarget.HIDDEN.releasesSoldOut()).isFalse();
    }

    @Test
    @DisplayName("HIDDEN·ALL은 숨김을 해제한다")
    void releasesHidden_trueForHiddenAndAll() {
        assertThat(ReleaseTarget.HIDDEN.releasesHidden()).isTrue();
        assertThat(ReleaseTarget.ALL.releasesHidden()).isTrue();
        assertThat(ReleaseTarget.SOLD_OUT.releasesHidden()).isFalse();
    }
}
