package com.tastyhouse.apicommon.exception;

import java.util.Optional;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;

import com.tastyhouse.application.shared.error.ErrorDescriptor;
import com.tastyhouse.application.shared.error.ErrorResponses;
import com.tastyhouse.apicommon.ratelimit.RateLimitException;

@RestControllerAdvice
class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(RateLimitException.class)
    public ProblemDetail handleRateLimitException(RateLimitException e) {
        log.warn("RateLimitException: {}", e.getMessage());
        return problemDetail(
            HttpStatus.TOO_MANY_REQUESTS.value(),
            ApiErrorCode.RATE_LIMIT_EXCEEDED.getCode(),
            ApiErrorCode.RATE_LIMIT_EXCEEDED.getDefaultMessage()
        );
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidationException(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
            .map(FieldError::getDefaultMessage)
            .collect(Collectors.joining(" "));
        log.warn("Validation failed: {}", message);
        return problemDetail(
            ApiErrorCode.INVALID_INPUT.getHttpStatusCode(),
            ApiErrorCode.INVALID_INPUT.getCode(),
            message.isBlank() ? ApiErrorCode.INVALID_INPUT.getDefaultMessage() : message
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleNotReadable(HttpMessageNotReadableException e) {
        log.warn("Request body not readable: {}", e.getMessage());
        return problemDetail(HttpStatus.BAD_REQUEST.value(), null, "요청 본문을 읽을 수 없습니다.");
    }

    @ExceptionHandler({BadCredentialsException.class, AuthenticationException.class})
    public ProblemDetail handleBadCredentials(Exception e) {
        log.warn("Authentication failed: {}", e.getMessage());
        return problemDetail(HttpStatus.UNAUTHORIZED.value(), null, "아이디 또는 비밀번호가 올바르지 않습니다.");
    }

    @ExceptionHandler({DisabledException.class, LockedException.class})
    public ProblemDetail handleDisabled(Exception e) {
        log.warn("Account unavailable: {}", e.getMessage());
        return problemDetail(HttpStatus.UNAUTHORIZED.value(), null, "비활성화되었거나 잠긴 계정입니다.");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException e) {
        log.warn("Access denied: {}", e.getMessage());
        return problemDetail(
            ApiErrorCode.ACCESS_DENIED.getHttpStatusCode(),
            ApiErrorCode.ACCESS_DENIED.getCode(),
            ApiErrorCode.ACCESS_DENIED.getDefaultMessage()
        );
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ProblemDetail handleMissingParameter(MissingServletRequestParameterException e) {
        String message = String.format("필수 파라미터 '%s'가 누락되었습니다.", e.getParameterName());
        log.warn("Missing request parameter: {}", message);
        return problemDetail(HttpStatus.BAD_REQUEST.value(), null, message);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        String message = String.format("파라미터 '%s'의 값 '%s'이(가) 올바르지 않습니다.", e.getName(), e.getValue());
        log.warn("Parameter type mismatch: {}", message);
        return problemDetail(HttpStatus.BAD_REQUEST.value(), null, message);
    }

    @ExceptionHandler(NoHandlerFoundException.class)
    public ProblemDetail handleNoHandlerFound(NoHandlerFoundException e) {
        String message = String.format("요청하신 API를 찾을 수 없습니다: %s %s", e.getHttpMethod(), e.getRequestURL());
        log.warn("No handler found: {}", message);
        return problemDetail(HttpStatus.NOT_FOUND.value(), null, message);
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception e) {
        Optional<ErrorDescriptor> resolved = ErrorResponses.resolve(e);
        if (resolved.isPresent()) {
            ErrorDescriptor descriptor = resolved.get();
            log.warn("BusinessException [{}]: {}", descriptor.code(), descriptor.message());
            return problemDetail(descriptor.status(), descriptor.code(), descriptor.message());
        }
        log.error("Unexpected error", e);
        return problemDetail(HttpStatus.INTERNAL_SERVER_ERROR.value(), null, "서버 오류가 발생했습니다.");
    }

    private ProblemDetail problemDetail(int statusCode, String errorCode, String message) {
        return ProblemDetails.of(statusCode, errorCode, message);
    }
}
