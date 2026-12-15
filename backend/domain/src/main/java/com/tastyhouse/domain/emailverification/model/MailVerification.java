package com.tastyhouse.domain.emailverification.model;

import java.time.LocalDateTime;

import com.tastyhouse.domain.emailverification.vo.MailVerificationId;
import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.exception.DomainException;
import com.tastyhouse.domain.shared.vo.VerificationCode;

public class MailVerification {

    public static final int EXPIRATION_MINUTES = 5;
    public static final int MAX_FAILED_ATTEMPTS = 5;

    private final Long id;
    private final String email;
    private final VerificationCode verificationCode;
    private MailVerificationStatus status;
    private final LocalDateTime expiresAt;
    private LocalDateTime verifiedAt;
    private int failedAttemptCount;
    private final LocalDateTime createdAt;

    private MailVerification(
        Long id,
        String email,
        VerificationCode verificationCode,
        MailVerificationStatus status,
        LocalDateTime expiresAt,
        LocalDateTime verifiedAt,
        int failedAttemptCount,
        LocalDateTime createdAt
    ) {
        this.id = id;
        this.email = email;
        this.verificationCode = verificationCode;
        this.status = status;
        this.expiresAt = expiresAt;
        this.verifiedAt = verifiedAt;
        this.failedAttemptCount = failedAttemptCount;
        this.createdAt = createdAt;
    }

    public static MailVerification create(String email) {
        LocalDateTime now = LocalDateTime.now();
        return new MailVerification(
            null,
            email,
            VerificationCode.generate(),
            MailVerificationStatus.PENDING,
            now.plusMinutes(EXPIRATION_MINUTES),
            null,
            0,
            now
        );
    }

    public static MailVerification reconstitute(
        Long id,
        String email,
        VerificationCode verificationCode,
        MailVerificationStatus status,
        LocalDateTime expiresAt,
        LocalDateTime verifiedAt,
        int failedAttemptCount,
        LocalDateTime createdAt
    ) {
        return new MailVerification(id, email, verificationCode, status, expiresAt, verifiedAt, failedAttemptCount, createdAt);
    }

    public MailVerificationId getMailVerificationId() {
        return MailVerificationId.of(this.id);
    }

    public void verify(VerificationCode inputCode, LocalDateTime now) {
        if (now.isAfter(this.expiresAt)) {
            this.status = MailVerificationStatus.EXPIRED;
            throw new DomainException(DomainErrorCode.MAIL_VERIFICATION_CODE_EXPIRED);
        }
        if (!this.verificationCode.equals(inputCode)) {
            this.failedAttemptCount++;
            if (this.failedAttemptCount >= MAX_FAILED_ATTEMPTS) {
                this.status = MailVerificationStatus.EXPIRED;
                throw new DomainException(DomainErrorCode.MAIL_VERIFICATION_ATTEMPTS_EXCEEDED);
            }
            throw new DomainException(DomainErrorCode.MAIL_VERIFICATION_CODE_MISMATCH);
        }
        this.status = MailVerificationStatus.VERIFIED;
        this.verifiedAt = now;
    }

    public Long getId() {
        return this.id;
    }

    public String getEmail() {
        return this.email;
    }

    public VerificationCode getVerificationCode() {
        return this.verificationCode;
    }

    public MailVerificationStatus getStatus() {
        return this.status;
    }

    public LocalDateTime getExpiresAt() {
        return this.expiresAt;
    }

    public LocalDateTime getVerifiedAt() {
        return this.verifiedAt;
    }

    public int getFailedAttemptCount() {
        return this.failedAttemptCount;
    }

    public LocalDateTime getCreatedAt() {
        return this.createdAt;
    }
}
