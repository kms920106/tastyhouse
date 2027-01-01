package com.tastyhouse.infrastructure.jpa.shared.persistence;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

public final class UniqueConstraintViolations {

    private UniqueConstraintViolations() {
    }

    public static boolean isViolationOf(DataIntegrityViolationException exception, String constraintName) {
        for (Throwable cause = exception.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                String violated = violation.getConstraintName();
                return violated != null && (violated.equals(constraintName) || violated.endsWith("." + constraintName));
            }
        }
        return false;
    }
}
