package com.dispatch.engine.model.dto;

import java.time.Instant;
import java.util.UUID;

public record DriverLocationUpdate(
        UUID driverId,
        double latitude,
        double longitude,
        Instant timestamp
) {}
