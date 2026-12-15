package com.tastyhouse.infrastructure.jpa.phoneverification.persistence;

import java.time.LocalDateTime;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import com.tastyhouse.infrastructure.jpa.shared.persistence.PhoneNumberEmbeddable;
import com.tastyhouse.infrastructure.jpa.shared.persistence.VerificationCodeEmbeddable;

@Entity
@Table(name = "SMS_VERIFICATION", indexes = {
    @Index(name = "idx_sms_verification_phone_number", columnList = "phone_number"),
    @Index(name = "idx_sms_verification_expires_at", columnList = "expires_at")
})
class SmsVerificationJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "phone_number", nullable = false, length = 11))
    private PhoneNumberEmbeddable phoneNumber;

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "verification_code", nullable = false, length = 6))
    private VerificationCodeEmbeddable verificationCode;

    @Column(name = "status", nullable = false, length = 20, columnDefinition = "VARCHAR(20)")
    private String status;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "verified_at")
    private LocalDateTime verifiedAt;

    @Column(name = "failed_attempt_count", nullable = false)
    private int failedAttemptCount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected SmsVerificationJpaEntity() {
    }

    private SmsVerificationJpaEntity(
        PhoneNumberEmbeddable phoneNumber,
        VerificationCodeEmbeddable verificationCode,
        String status,
        LocalDateTime expiresAt,
        LocalDateTime verifiedAt,
        int failedAttemptCount,
        LocalDateTime createdAt
    ) {
        this.phoneNumber = phoneNumber;
        this.verificationCode = verificationCode;
        this.status = status;
        this.expiresAt = expiresAt;
        this.verifiedAt = verifiedAt;
        this.failedAttemptCount = failedAttemptCount;
        this.createdAt = createdAt;
    }

    static SmsVerificationJpaEntity create(
        PhoneNumberEmbeddable phoneNumber,
        VerificationCodeEmbeddable verificationCode,
        String status,
        LocalDateTime expiresAt,
        LocalDateTime verifiedAt,
        int failedAttemptCount,
        LocalDateTime createdAt
    ) {
        return new SmsVerificationJpaEntity(phoneNumber, verificationCode, status, expiresAt, verifiedAt, failedAttemptCount, createdAt);
    }

    void applyChanges(String status, LocalDateTime verifiedAt, int failedAttemptCount) {
        this.status = status;
        this.verifiedAt = verifiedAt;
        this.failedAttemptCount = failedAttemptCount;
    }

    public Long getId() {
        return this.id;
    }

    public PhoneNumberEmbeddable getPhoneNumber() {
        return this.phoneNumber;
    }

    public VerificationCodeEmbeddable getVerificationCode() {
        return this.verificationCode;
    }

    public String getStatus() {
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
