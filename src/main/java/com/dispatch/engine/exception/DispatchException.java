package com.dispatch.engine.exception;

import lombok.Getter;

import java.util.UUID;

@Getter
public class DispatchException extends RuntimeException {

    public enum ErrorCode {
        NO_DRIVERS_AVAILABLE,
        INVALID_STATE_TRANSITION,
        ORDER_NOT_FOUND,
        DRIVER_NOT_FOUND,
        ASSIGNMENT_TIMEOUT,
        MAX_RETRIES_EXCEEDED
    }

    private final ErrorCode errorCode;

    public DispatchException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public DispatchException(String message) {
        super(message);
        this.errorCode = null;
    }

    public DispatchException(String message, Throwable cause) {
        super(message, cause);
        this.errorCode = null;
    }

    public static DispatchException driverNotFound(UUID driverId) {
        return new DispatchException(ErrorCode.DRIVER_NOT_FOUND, "Driver not found: " + driverId);
    }

    public static DispatchException orderNotFound(UUID orderId) {
        return new DispatchException(ErrorCode.ORDER_NOT_FOUND, "Order not found: " + orderId);
    }

    public static DispatchException invalidStateTransition(String entityType, String from, String to) {
        return new DispatchException(ErrorCode.INVALID_STATE_TRANSITION,
                "Invalid %s state transition: %s -> %s".formatted(entityType, from, to));
    }

    public static DispatchException noDriversAvailable() {
        return new DispatchException(ErrorCode.NO_DRIVERS_AVAILABLE, "No drivers available for dispatch");
    }

    public static DispatchException maxRetriesExceeded(UUID orderId, int retryCount) {
        return new DispatchException(ErrorCode.MAX_RETRIES_EXCEEDED,
                "Order %s failed after %d retries".formatted(orderId, retryCount));
    }
}
