package com.dispatch.engine.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(DispatchException.class)
    public ResponseEntity<ErrorResponse> handleDispatchException(DispatchException ex) {
        HttpStatus status = ex.getErrorCode() != null
                ? mapErrorCodeToStatus(ex.getErrorCode())
                : HttpStatus.INTERNAL_SERVER_ERROR;
        String code = ex.getErrorCode() != null ? ex.getErrorCode().name() : "DISPATCH_ERROR";
        ErrorResponse response = new ErrorResponse(Instant.now(), status.value(), code, ex.getMessage());
        log.warn("Dispatch error: code={}, message={}", code, ex.getMessage());
        return ResponseEntity.status(status).body(response);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ErrorResponse> handleIllegalStateException(IllegalStateException ex) {
        ErrorResponse response = new ErrorResponse(
                Instant.now(), HttpStatus.CONFLICT.value(), "INVALID_STATE_TRANSITION", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGenericException(Exception ex) {
        log.error("Unexpected error", ex);
        ErrorResponse response = new ErrorResponse(
                Instant.now(), HttpStatus.INTERNAL_SERVER_ERROR.value(), "INTERNAL_ERROR",
                "An unexpected error occurred");
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
    }

    private HttpStatus mapErrorCodeToStatus(DispatchException.ErrorCode errorCode) {
        return switch (errorCode) {
            case NO_DRIVERS_AVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
            case INVALID_STATE_TRANSITION -> HttpStatus.CONFLICT;
            case ORDER_NOT_FOUND, DRIVER_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case ASSIGNMENT_TIMEOUT -> HttpStatus.REQUEST_TIMEOUT;
            case MAX_RETRIES_EXCEEDED -> HttpStatus.TOO_MANY_REQUESTS;
        };
    }

    public record ErrorResponse(Instant timestamp, int status, String errorCode, String message) {}
}
