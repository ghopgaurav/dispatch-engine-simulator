package com.dispatch.engine.model.dto;

import com.dispatch.engine.model.enums.DriverStatus;
import com.dispatch.engine.model.enums.VehicleType;
import lombok.Builder;

import java.time.Instant;
import java.util.UUID;

@Builder
public record DriverDTO(
        UUID id,
        String name,
        DriverStatus status,
        double latitude,
        double longitude,
        VehicleType vehicleType,
        double rating,
        UUID currentOrderId,
        Instant lastHeartbeat,
        Instant createdAt,
        Instant updatedAt
) {}
