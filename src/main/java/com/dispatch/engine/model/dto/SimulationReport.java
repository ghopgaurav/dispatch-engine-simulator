package com.dispatch.engine.model.dto;

import lombok.Builder;

import java.time.Duration;
import java.time.Instant;

@Builder
public record SimulationReport(
        long totalOrdersCreated,
        long totalDispatched,
        long successfulDispatches,
        long failedDispatches,
        long retriedDispatches,
        double successRate,
        double avgLatencyMs,
        double p50LatencyMs,
        double p95LatencyMs,
        double p99LatencyMs,
        double ordersPerSecond,
        long availableDrivers,
        long busyDrivers,
        Duration totalDuration,
        Instant startedAt,
        Instant completedAt
) {}
