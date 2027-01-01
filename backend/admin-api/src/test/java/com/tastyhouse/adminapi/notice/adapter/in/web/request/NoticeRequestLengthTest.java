package com.tastyhouse.adminapi.notice.adapter.in.web.request;

import java.util.Set;
import java.util.stream.Collectors;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NoticeRequestLengthTest {

    private static final String TITLE_MAX = "가".repeat(200);
    private static final String CONTENT_MAX = "가".repeat(1000);

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void openValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @Test
    @DisplayName("제목 200자·내용 1000자는 등록과 수정 모두 통과한다")
    void acceptsMaxLength() {
        assertThat(invalidFields(new NoticeCreateRequest(TITLE_MAX, CONTENT_MAX, true))).isEmpty();
        assertThat(invalidFields(new NoticeUpdateRequest(TITLE_MAX, CONTENT_MAX, true))).isEmpty();
    }

    @Test
    @DisplayName("제목 201자·내용 1001자는 등록과 수정 모두 두 필드가 거절된다")
    void rejectsOverMaxLength() {
        String title = TITLE_MAX + "가";
        String content = CONTENT_MAX + "가";

        assertThat(invalidFields(new NoticeCreateRequest(title, content, true)))
            .containsExactlyInAnyOrder("title", "content");
        assertThat(invalidFields(new NoticeUpdateRequest(title, content, true)))
            .containsExactlyInAnyOrder("title", "content");
    }

    private Set<String> invalidFields(Object request) {
        return validator.validate(request).stream()
            .map(violation -> violation.getPropertyPath().toString())
            .collect(Collectors.toSet());
    }
}
