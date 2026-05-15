package com.dispatch.engine.simulation;

import com.dispatch.engine.model.dto.*;
import com.dispatch.engine.model.enums.DriverStatus;
import com.dispatch.engine.model.enums.VehicleType;
import com.dispatch.engine.service.DriverService;
import com.dispatch.engine.service.OrderService;
import com.dispatch.engine.service.dispatch.DispatchEngine;
import com.dispatch.engine.service.metrics.DispatchMetricsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

@Slf4j
@Component
public class LoadSimulator {

    private final DriverService driverService;
    private final OrderService orderService;
    private final DispatchEngine dispatchEngine;
    private final DispatchMetricsService metricsService;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final ConcurrentLinkedDeque<Long> latencies = new ConcurrentLinkedDeque<>();
    private final AtomicLong totalOrdersCreated = new AtomicLong(0);
    private final AtomicLong totalDispatched = new AtomicLong(0);
    private final AtomicLong successfulDispatches = new AtomicLong(0);
    private final AtomicLong failedDispatches = new AtomicLong(0);
    private final AtomicLong retriedDispatches = new AtomicLong(0);

    private ScheduledExecutorService scheduler;
    private ExecutorService workerPool;
    private SimulationConfig currentConfig;
    private Instant startedAt;
    private Instant completedAt;
    private final List<UUID> registeredDriverIds = new CopyOnWriteArrayList<>();

    public LoadSimulator(DriverService driverService, OrderService orderService,
                         DispatchEngine dispatchEngine, DispatchMetricsService metricsService) {
        this.driverService = driverService;
        this.orderService = orderService;
        this.dispatchEngine = dispatchEngine;
        this.metricsService = metricsService;
    }

    public synchronized void startSimulation(SimulationConfig config) {
        if (!running.compareAndSet(false, true)) {
            throw new IllegalStateException("Simulation is already running");
        }

        resetState();
        this.currentConfig = config;
        this.startedAt = Instant.now();

        this.scheduler = Executors.newScheduledThreadPool(4);
        this.workerPool = Executors.newFixedThreadPool(
                Math.min(config.ordersPerSecond(), Runtime.getRuntime().availableProcessors() * 4));

        log.info("Starting simulation: registering {} drivers", config.numberOfDrivers());
        registerDrivers(config);

        log.info("Starting order generation at {} orders/sec", config.ordersPerSecond());
        scheduleOrderGeneration(config);

        scheduler.scheduleAtFixedRate(this::simulateDriverMovement, 5, 5, TimeUnit.SECONDS);

        scheduler.schedule(() -> {
            log.info("Simulation duration elapsed, stopping");
            stopSimulation();
        }, config.durationSeconds(), TimeUnit.SECONDS);
    }

    public synchronized void stopSimulation() {
        if (!running.compareAndSet(true, false)) return;

        this.completedAt = Instant.now();
        log.info("Stopping simulation. Total orders: {}, dispatched: {}",
                totalOrdersCreated.get(), totalDispatched.get());

        if (scheduler != null && !scheduler.isShutdown()) scheduler.shutdownNow();
        if (workerPool != null && !workerPool.isShutdown()) workerPool.shutdownNow();
    }

    public boolean isRunning() {
        return running.get();
    }

    public SimulationReport getReport() {
        if (startedAt == null) return null;

        Instant end = completedAt != null ? completedAt : Instant.now();
        Duration duration = Duration.between(startedAt, end);
        long totalOrders = totalOrdersCreated.get();
        long dispatched = totalDispatched.get();
        long successes = successfulDispatches.get();

        List<Long> sortedLatencies = new ArrayList<>(latencies);
        Collections.sort(sortedLatencies);

        double avgLatency = sortedLatencies.stream().mapToLong(Long::longValue).average().orElse(0.0);

        long availableDrivers = 0;
        long busyDrivers = 0;
        try {
            Map<String, Long> stats = driverService.getDriverStatsByStatus();
            availableDrivers = stats.getOrDefault("AVAILABLE", 0L);
            busyDrivers = stats.getOrDefault("BUSY", 0L)
                    + stats.getOrDefault("ASSIGNED", 0L)
                    + stats.getOrDefault("EN_ROUTE", 0L);
        } catch (Exception e) {
            log.warn("Failed to get driver stats for report", e);
        }

        return SimulationReport.builder()
                .totalOrdersCreated(totalOrders)
                .totalDispatched(dispatched)
                .successfulDispatches(successes)
                .failedDispatches(failedDispatches.get())
                .retriedDispatches(retriedDispatches.get())
                .successRate(dispatched > 0 ? (double) successes / dispatched * 100.0 : 0.0)
                .avgLatencyMs(avgLatency)
                .p50LatencyMs(calculatePercentile(sortedLatencies, 50.0))
                .p95LatencyMs(calculatePercentile(sortedLatencies, 95.0))
                .p99LatencyMs(calculatePercentile(sortedLatencies, 99.0))
                .ordersPerSecond(duration.toSeconds() > 0 ? (double) totalOrders / duration.toSeconds() : 0.0)
                .availableDrivers(availableDrivers)
                .busyDrivers(busyDrivers)
                .totalDuration(duration)
                .startedAt(startedAt)
                .completedAt(completedAt)
                .build();
    }

    private void resetState() {
        latencies.clear();
        registeredDriverIds.clear();
        totalOrdersCreated.set(0);
        totalDispatched.set(0);
        successfulDispatches.set(0);
        failedDispatches.set(0);
        retriedDispatches.set(0);
        startedAt = null;
        completedAt = null;
    }

    private void registerDrivers(SimulationConfig config) {
        VehicleType[] types = VehicleType.values();
        Random rng = new Random();

        for (int i = 0; i < config.numberOfDrivers(); i++) {
            try {
                double[] point = generateRandomPoint(
                        config.centerLatitude(), config.centerLongitude(), config.areaRadiusKm());

                CreateDriverRequest req = new CreateDriverRequest(
                        "SimDriver-" + i, types[rng.nextInt(types.length)], point[0], point[1]);

                DriverDTO driver = driverService.registerDriver(req);
                registeredDriverIds.add(driver.id());
            } catch (Exception e) {
                log.warn("Failed to register driver {}: {}", i, e.getMessage());
            }
        }
        log.info("Registered {} drivers successfully", registeredDriverIds.size());
    }

    private void scheduleOrderGeneration(SimulationConfig config) {
        long intervalMs = Math.max(1, 1000L / config.ordersPerSecond());
        final AtomicLong orderCount = new AtomicLong(0);
        final long maxOrders = config.numberOfOrders();
        final long burstStartMs = (long) (config.durationSeconds() * 0.4 * 1000);
        final long burstEndMs = burstStartMs + 10_000;

        scheduler.scheduleAtFixedRate(() -> {
            if (!running.get() || orderCount.get() >= maxOrders) return;

            long elapsedMs = Duration.between(startedAt, Instant.now()).toMillis();
            int batchSize = 1;
            if (config.enableBurstyLoad() && elapsedMs >= burstStartMs && elapsedMs <= burstEndMs) {
                batchSize = 3;
            }

            for (int i = 0; i < batchSize && orderCount.get() < maxOrders; i++) {
                if (orderCount.incrementAndGet() > maxOrders) break;
                workerPool.submit(() -> createAndDispatchOrder(config));
            }
        }, 0, intervalMs, TimeUnit.MILLISECONDS);
    }

    private void createAndDispatchOrder(SimulationConfig config) {
        long startNanos = System.nanoTime();
        try {
            double[] pickup = generateRandomPoint(
                    config.centerLatitude(), config.centerLongitude(), config.areaRadiusKm());
            double[] dropoff = generateRandomPoint(
                    config.centerLatitude(), config.centerLongitude(), config.areaRadiusKm());

            CreateOrderRequest orderReq = new CreateOrderRequest(
                    UUID.randomUUID(),
                    pickup[0], pickup[1], "Sim Pickup",
                    dropoff[0], dropoff[1], "Sim Dropoff",
                    null,
                    ThreadLocalRandom.current().nextInt(0, 3));

            OrderDTO order = orderService.createOrder(orderReq);
            totalOrdersCreated.incrementAndGet();

            DispatchResponse response = dispatchEngine.dispatchOrder(order.id());
            totalDispatched.incrementAndGet();

            long latencyMs = (System.nanoTime() - startNanos) / 1_000_000;
            latencies.add(latencyMs);

            if ("OFFERED".equals(response.status())) {
                successfulDispatches.incrementAndGet();
            } else if ("RETRY_SCHEDULED".equals(response.status())) {
                retriedDispatches.incrementAndGet();
            } else {
                failedDispatches.incrementAndGet();
            }
        } catch (Exception e) {
            long latencyMs = (System.nanoTime() - startNanos) / 1_000_000;
            latencies.add(latencyMs);
            failedDispatches.incrementAndGet();
            log.debug("Order dispatch failed: {}", e.getMessage());
        }
    }

    private void simulateDriverMovement() {
        if (!running.get()) return;
        Random rng = ThreadLocalRandom.current();

        for (UUID driverId : registeredDriverIds) {
            try {
                DriverDTO driver = driverService.getDriver(driverId);
                if (driver.status() == DriverStatus.AVAILABLE && driver.latitude() != 0.0) {
                    double latShift = (rng.nextDouble() - 0.5) * 0.002;
                    double lngShift = (rng.nextDouble() - 0.5) * 0.002;
                    driverService.updateLocation(driverId, new DriverLocationUpdate(
                            driverId, driver.latitude() + latShift, driver.longitude() + lngShift, Instant.now()));
                }
            } catch (Exception e) {
                log.trace("Error simulating driver {}: {}", driverId, e.getMessage());
            }
        }
    }

    double[] generateRandomPoint(double centerLat, double centerLng, double radiusKm) {
        Random rng = ThreadLocalRandom.current();
        double radiusInDeg = radiusKm / 111.32;
        double u = rng.nextDouble();
        double v = rng.nextDouble();
        double w = radiusInDeg * Math.sqrt(u);
        double t = 2 * Math.PI * v;
        double lat = w * Math.cos(t);
        double lng = w * Math.sin(t) / Math.cos(Math.toRadians(centerLat));
        return new double[]{centerLat + lat, centerLng + lng};
    }

    double calculatePercentile(List<Long> sortedLatencies, double percentile) {
        if (sortedLatencies.isEmpty()) return 0.0;
        int index = (int) Math.ceil(percentile / 100.0 * sortedLatencies.size()) - 1;
        index = Math.max(0, Math.min(index, sortedLatencies.size() - 1));
        return sortedLatencies.get(index);
    }
}
