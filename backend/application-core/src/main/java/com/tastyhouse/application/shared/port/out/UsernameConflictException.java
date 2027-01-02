package com.tastyhouse.application.shared.port.out;

public class UsernameConflictException extends RuntimeException {

    public UsernameConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}
