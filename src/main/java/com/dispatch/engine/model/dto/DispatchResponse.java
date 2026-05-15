package com.dispatch.engine.model.dto;

import java.util.UUID;

public record DispatchResponse(
        UUID assignmentId,
        UUID orderId,
        UUID driverId,
        double score,
        double distanceKm,
        String status
) {}
