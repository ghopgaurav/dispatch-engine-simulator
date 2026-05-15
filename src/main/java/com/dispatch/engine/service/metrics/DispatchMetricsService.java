package com.dispatch.engine.service.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

@Slf4j
@Component
public class DispatchMetricsService {

    private static final int MAX_LATENCY_ENTRIES = 10_000;

    private final Counter successCounter;
    private final Counter failureCounter;
    private final Counter retryCounter;
    private final Counter timeoutCounter;
    private final Timer dispatchLatencyTimer;
    private final AtomicLong pendingOrdersGauge;
    private final AtomicLong availableDriversGauge;
    private final ConcurrentLinkedDeque<Long> latencies = new ConcurrentLinkedDeque<>();

    public DispatchMetricsService(MeterRegistry meterRegistry) {
        this.successCounter = Counter.builder("dispatch_total")
                .tag("status", "success")
                .description("Total successful dispatches")
                .register(meterRegistry);

        this.failureCounter = Counter.builder("dispatch_total")
                .tag("status", "failure")
                .description("Total failed dispatches")
                .register(meterRegistry);

        this.retryCounter = Counter.builder("dispatch_total")
                .tag("status", "retry")
                .description("Total dispatch retries")
                .register(meterRegistry);

        this.timeoutCounter = Counter.builder("assignment_timeout_total")
                .description("Total assignment timeouts")
                .register(meterRegistry);

        this.dispatchLatencyTimer = Timer.builder("dispatch_latency")
                .description("Dispatch latency histogram")
                .publishPercentileHistogram()
                .register(meterRegistry);

        this.pendingOrdersGauge = new AtomicLong(0);
        meterRegistry.gauge("pending_orders_count", pendingOrdersGauge);

        this.availableDriversGauge = new AtomicLong(0);
        meterRegistry.gauge("available_drivers_count", availableDriversGauge);
    }

    public void recordDispatch(boolean success, long latencyMs) {
        if (success) {
            successCounter.increment();
        } else {
            failureCounter.increment();
        }
        dispatchLatencyTimer.record(Duration.ofMillis(latencyMs));
        addLatency(latencyMs);
    }

    public void recordRetry() {
        retryCounter.increment();
    }

    public void recordTimeout() {
        timeoutCounter.increment();
    }

    public void setPendingOrdersCount(long count) {
        pendingOrdersGauge.set(count);
    }

    public void setAvailableDriversCount(long count) {
        availableDriversGauge.set(count);
    }

    public double getP95Latency() {
        List<Long> sorted = latencies.stream().sorted().collect(Collectors.toList());
        if (sorted.isEmpty()) {
            return 0.0;
        }
        int index = (int) Math.ceil(sorted.size() * 0.95) - 1;
        return sorted.get(Math.max(0, index));
    }

    public double getSuccessRate() {
        double total = successCounter.count() + failureCounter.count();
        if (total == 0) {
            return 0.0;
        }
        return successCounter.count() / total;
    }

    public double getAverageLatency() {
        if (latencies.isEmpty()) {
            return 0.0;
        }
        return latencies.stream()
                .mapToLong(Long::longValue)
                .average()
                .orElse(0.0);
    }

    public long getTotalDispatched() {
        return (long) (successCounter.count() + failureCounter.count());
    }

    public long getSuccessCount() {
        return (long) successCounter.count();
    }

    public long getFailCount() {
        return (long) failureCounter.count();
    }

    public long getPendingOrdersCount() {
        return pendingOrdersGauge.get();
    }

    public long getAvailableDriversCount() {
        return availableDriversGauge.get();
    }

    private void addLatency(long latencyMs) {
        latencies.addLast(latencyMs);
        while (latencies.size() > MAX_LATENCY_ENTRIES) {
            latencies.pollFirst();
        }
    }
}
