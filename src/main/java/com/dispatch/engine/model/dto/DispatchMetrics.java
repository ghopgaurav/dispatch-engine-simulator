package com.dispatch.engine.model.dto;

import lombok.Builder;

import java.time.Instant;

@Builder
public record DispatchMetrics(
        long totalDispatched,
        long successCount,
        long failCount,
        double avgLatencyMs,
        double p95LatencyMs,
        double successRate,
        long pendingOrders,
        long availableDrivers,
        Instant timestamp
) {}
