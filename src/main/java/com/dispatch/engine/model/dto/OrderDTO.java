package com.dispatch.engine.model.dto;

import com.dispatch.engine.model.enums.OrderStatus;
import com.dispatch.engine.model.enums.VehicleType;
import lombok.Builder;

import java.time.Instant;
import java.util.UUID;

@Builder
public record OrderDTO(
        UUID id,
        UUID customerId,
        OrderStatus status,
        double pickupLatitude,
        double pickupLongitude,
        double dropoffLatitude,
        double dropoffLongitude,
        String pickupAddress,
        String dropoffAddress,
        VehicleType vehicleTypeRequired,
        int priority,
        int retryCount,
        UUID assignedDriverId,
        Integer estimatedPickupTimeSeconds,
        Instant createdAt,
        Instant updatedAt,
        Instant dispatchedAt,
        Instant completedAt
) {}
