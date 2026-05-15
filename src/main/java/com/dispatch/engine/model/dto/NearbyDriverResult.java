package com.dispatch.engine.model.dto;

import com.dispatch.engine.model.enums.VehicleType;

import java.util.UUID;

public record NearbyDriverResult(
        UUID driverId,
        double distanceKm,
        double rating,
        VehicleType vehicleType,
        double score
) {}
