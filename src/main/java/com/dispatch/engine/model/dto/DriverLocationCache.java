package com.dispatch.engine.model.dto;

import java.util.UUID;

public record DriverLocationCache(
        UUID driverId,
        double distanceKm
) {}
