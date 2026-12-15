package com.tastyhouse.application.auth.service;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.exception.DomainException;

import static org.assertj.core.api.Assertions.assertThat;

class VerificationAttemptTransactionGuardTest {

    @Test
    @DisplayName("SMS 인증 확인 서비스는 DomainException에도 롤백하지 않아 오답 횟수가 커밋된다")
    void smsConfirmServiceKeepsFailedAttemptOnDomainException() throws Exception {
        Class<?> type = Class.forName("com.tastyhouse.application.phoneverification.service.SmsVerificationConfirmService");

        assertThat(noRollbackFor(type.getAnnotation(Transactional.class))).contains(DomainException.class);
    }

    @Test
    @DisplayName("메일 인증 확인 서비스는 DomainException에도 롤백하지 않아 오답 횟수가 커밋된다")
    void mailConfirmServiceKeepsFailedAttemptOnDomainException() throws Exception {
        Class<?> type = Class.forName("com.tastyhouse.application.emailverification.service.MailVerificationConfirmService");

        assertThat(noRollbackFor(type.getAnnotation(Transactional.class))).contains(DomainException.class);
    }

    @Test
    @DisplayName("비밀번호 재설정 인증번호 검증은 DomainException에도 롤백하지 않아 오답 횟수가 커밋된다")
    void passwordResetVerifyKeepsFailedAttemptOnDomainException() throws Exception {
        Class<?> type = AuthPasswordResetService.class;

        Transactional transactional = type.getDeclaredMethod("verifyPasswordResetCode", String.class, String.class)
            .getAnnotation(Transactional.class);

        assertThat(noRollbackFor(transactional)).contains(DomainException.class);
    }

    @Test
    @DisplayName("인증번호 확인 경로의 안쪽 빈은 DomainException에 롤백하는 트랜잭션 경계를 새로 만들지 않는다")
    void innerBeansOnConfirmPathDoNotOpenRollbackOnlyBoundary() throws Exception {
        List<Class<?>> innerBeans = List.of(
            Class.forName("com.tastyhouse.application.phoneverification.service.SmsVerificationService"),
            Class.forName("com.tastyhouse.application.emailverification.service.MailVerificationService"),
            MemberPasswordResetCodeVerifyService.class
        );

        for (Class<?> type : innerBeans) {
            assertKeepsDomainException(type.getAnnotation(Transactional.class));
            for (Method method : type.getDeclaredMethods()) {
                assertKeepsDomainException(method.getAnnotation(Transactional.class));
            }
        }
    }

    private static void assertKeepsDomainException(Transactional transactional) {
        if (transactional != null) {
            assertThat(transactional.noRollbackFor()).contains(DomainException.class);
        }
    }

    private static Class<?>[] noRollbackFor(Transactional transactional) {
        assertThat(transactional).isNotNull();
        return Arrays.stream(transactional.noRollbackFor()).toArray(Class<?>[]::new);
    }
}
