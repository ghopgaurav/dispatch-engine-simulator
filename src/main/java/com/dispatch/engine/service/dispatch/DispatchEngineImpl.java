package com.dispatch.engine.service.dispatch;

import com.dispatch.engine.config.DispatchProperties;
import com.dispatch.engine.exception.DispatchException;
import com.dispatch.engine.kafka.DispatchEventPublisher;
import com.dispatch.engine.model.dto.DispatchMetrics;
import com.dispatch.engine.model.dto.DispatchResponse;
import com.dispatch.engine.model.dto.NearbyDriverResult;
import com.dispatch.engine.model.entity.DispatchAssignment;
import com.dispatch.engine.model.entity.Driver;
import com.dispatch.engine.model.entity.Order;
import com.dispatch.engine.model.enums.AssignmentStatus;
import com.dispatch.engine.model.enums.DriverStatus;
import com.dispatch.engine.model.enums.EventType;
import com.dispatch.engine.model.enums.OrderStatus;
import com.dispatch.engine.model.event.DispatchEvent;
import com.dispatch.engine.repository.DispatchAssignmentRepository;
import com.dispatch.engine.repository.DriverRepository;
import com.dispatch.engine.repository.OrderRepository;
import com.dispatch.engine.service.DriverService;
import com.dispatch.engine.service.metrics.DispatchMetricsService;
import com.dispatch.engine.service.scoring.ProximityScorer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
public class DispatchEngineImpl implements DispatchEngine {

    private static final String PENDING_ORDERS_QUEUE = "dispatch:pending_orders";

    private final OrderRepository orderRepository;
    private final DriverRepository driverRepository;
    private final DispatchAssignmentRepository assignmentRepository;
    private final DriverService driverService;
    private final ProximityScorer proximityScorer;
    private final DispatchEventPublisher eventPublisher;
    private final DispatchMetricsService metricsService;
    private final DispatchProperties dispatchProperties;
    private final RedisTemplate<String, Object> redisTemplate;

    public DispatchEngineImpl(OrderRepository orderRepository,
                              DriverRepository driverRepository,
                              DispatchAssignmentRepository assignmentRepository,
                              DriverService driverService,
                              ProximityScorer proximityScorer,
                              DispatchEventPublisher eventPublisher,
                              DispatchMetricsService metricsService,
                              DispatchProperties dispatchProperties,
                              RedisTemplate<String, Object> redisTemplate) {
        this.orderRepository = orderRepository;
        this.driverRepository = driverRepository;
        this.assignmentRepository = assignmentRepository;
        this.driverService = driverService;
        this.proximityScorer = proximityScorer;
        this.eventPublisher = eventPublisher;
        this.metricsService = metricsService;
        this.dispatchProperties = dispatchProperties;
        this.redisTemplate = redisTemplate;
    }

    @Override
    @Transactional
    public DispatchResponse dispatchOrder(UUID orderId) {
        long startTime = System.currentTimeMillis();
        boolean success = false;

        try {
            Order order = orderRepository.findById(orderId)
                    .orElseThrow(() -> DispatchException.orderNotFound(orderId));

            validateOrderState(order);

            if (order.getStatus() == OrderStatus.PENDING) {
                order.transitionTo(OrderStatus.DISPATCHING);
                orderRepository.save(order);
            }

            List<NearbyDriverResult> candidates = driverService.findNearbyDrivers(
                    order.getPickupLatitude(),
                    order.getPickupLongitude(),
                    dispatchProperties.getSearchRadiusKm(),
                    order.getVehicleTypeRequired());

            if (candidates.isEmpty()) {
                return handleNoDriversFound(order);
            }

            List<NearbyDriverResult> ranked = proximityScorer.rankDrivers(
                    candidates, order.getPriority(), dispatchProperties.getSearchRadiusKm());

            NearbyDriverResult topCandidate = ranked.get(0);
            DispatchResponse response = assignDriver(order, topCandidate);
            success = true;
            return response;

        } finally {
            long latencyMs = System.currentTimeMillis() - startTime;
            metricsService.recordDispatch(success, latencyMs);
            eventPublisher.publishMetric("dispatch_latency", Map.of(
                    "orderId", orderId.toString(),
                    "latencyMs", latencyMs,
                    "success", success));
        }
    }

    @Override
    @Scheduled(fixedDelayString = "${dispatch.batch-interval-ms:1000}")
    public void processPendingOrders() {
        int batchSize = dispatchProperties.getBatchSize();
        int processed = 0;
        int succeeded = 0;
        int failed = 0;

        for (int i = 0; i < batchSize; i++) {
            Object orderIdObj = redisTemplate.opsForList().leftPop(PENDING_ORDERS_QUEUE);
            if (orderIdObj == null) break;

            UUID orderId = UUID.fromString(orderIdObj.toString());
            processed++;

            try {
                dispatchOrder(orderId);
                succeeded++;
            } catch (Exception e) {
                failed++;
                log.error("Failed to dispatch order {} in batch", orderId, e);
            }
        }

        if (processed > 0) {
            log.info("Batch dispatch: processed={}, succeeded={}, failed={}", processed, succeeded, failed);
            eventPublisher.publishEvent(DispatchEvent.of(
                    EventType.DISPATCH_BATCH_PROCESSED, UUID.randomUUID(), "BATCH",
                    Map.of("processed", processed, "succeeded", succeeded, "failed", failed)));
        }

        updateGaugeMetrics();
    }

    @Override
    @Scheduled(fixedDelayString = "${dispatch.timeout-check-interval-ms:5000}")
    @Transactional
    public void handleAssignmentTimeout() {
        Instant expiredBefore = Instant.now().minusSeconds(dispatchProperties.getAssignmentTimeoutSeconds());
        List<DispatchAssignment> expired = assignmentRepository.findExpiredAssignments(
                AssignmentStatus.OFFERED, expiredBefore);

        for (DispatchAssignment assignment : expired) {
            try {
                assignment.setStatus(AssignmentStatus.EXPIRED);
                assignment.setExpiredAt(Instant.now());
                assignmentRepository.save(assignment);

                Driver driver = driverRepository.findById(assignment.getDriverId()).orElse(null);
                if (driver != null && driver.getStatus() == DriverStatus.ASSIGNED) {
                    driver.transitionTo(DriverStatus.AVAILABLE);
                    driver.setCurrentOrderId(null);
                    driverRepository.save(driver);
                }

                Order order = orderRepository.findById(assignment.getOrderId()).orElse(null);
                if (order != null) {
                    redisTemplate.opsForList().rightPush(PENDING_ORDERS_QUEUE, order.getId().toString());
                }

                eventPublisher.publishEvent(DispatchEvent.of(
                        EventType.ASSIGNMENT_EXPIRED, assignment.getId(), "ASSIGNMENT",
                        Map.of("orderId", assignment.getOrderId().toString(),
                                "driverId", assignment.getDriverId().toString())));

                metricsService.recordTimeout();
                log.info("Assignment expired: id={}, orderId={}", assignment.getId(), assignment.getOrderId());
            } catch (Exception e) {
                log.error("Error handling assignment timeout: id={}", assignment.getId(), e);
            }
        }
    }

    @Override
    @Transactional
    public void retryFailedDispatch(UUID orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> DispatchException.orderNotFound(orderId));

        order.incrementRetry();

        if (order.getRetryCount() <= dispatchProperties.getMaxRetryAttempts()) {
            orderRepository.save(order);
            metricsService.recordRetry();
            redisTemplate.opsForList().rightPush(PENDING_ORDERS_QUEUE, orderId.toString());

            eventPublisher.publishEvent(DispatchEvent.of(
                    EventType.DISPATCH_RETRY, orderId, "ORDER",
                    Map.of("retryCount", order.getRetryCount(),
                            "maxRetries", dispatchProperties.getMaxRetryAttempts())));

            log.info("Order queued for retry: orderId={}, attempt={}/{}",
                    orderId, order.getRetryCount(), dispatchProperties.getMaxRetryAttempts());
        } else {
            order.transitionTo(OrderStatus.FAILED);
            orderRepository.save(order);

            eventPublisher.publishEvent(DispatchEvent.of(
                    EventType.ORDER_FAILED, orderId, "ORDER",
                    Map.of("reason", "Max retries exceeded", "retryCount", order.getRetryCount())));

            log.warn("Order failed after max retries: orderId={}", orderId);
        }
    }

    @Override
    public DispatchMetrics getMetrics() {
        return DispatchMetrics.builder()
                .totalDispatched(metricsService.getTotalDispatched())
                .successCount(metricsService.getSuccessCount())
                .failCount(metricsService.getFailCount())
                .avgLatencyMs(metricsService.getAverageLatency())
                .p95LatencyMs(metricsService.getP95Latency())
                .successRate(metricsService.getSuccessRate())
                .pendingOrders(metricsService.getPendingOrdersCount())
                .availableDrivers(metricsService.getAvailableDriversCount())
                .timestamp(Instant.now())
                .build();
    }

    private void validateOrderState(Order order) {
        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.DISPATCHING) {
            throw new DispatchException(DispatchException.ErrorCode.INVALID_STATE_TRANSITION,
                    "Order %s is in invalid state for dispatch: %s".formatted(order.getId(), order.getStatus()));
        }
    }

    private DispatchResponse assignDriver(Order order, NearbyDriverResult candidate) {
        Driver driver = driverService.getDriverEntity(candidate.driverId());

        DispatchAssignment assignment = DispatchAssignment.builder()
                .orderId(order.getId())
                .driverId(driver.getId())
                .status(AssignmentStatus.OFFERED)
                .score(BigDecimal.valueOf(candidate.score()))
                .distanceKm(BigDecimal.valueOf(candidate.distanceKm()))
                .attemptNumber(order.getRetryCount() + 1)
                .offeredAt(Instant.now())
                .build();
        assignmentRepository.save(assignment);

        driver.transitionTo(DriverStatus.ASSIGNED);
        driver.setCurrentOrderId(order.getId());
        driverRepository.save(driver);

        order.setAssignedDriverId(driver.getId());
        order.transitionTo(OrderStatus.ASSIGNED);
        order.setDispatchedAt(Instant.now());
        orderRepository.save(order);

        eventPublisher.publishEvent(DispatchEvent.of(
                EventType.ASSIGNMENT_OFFERED, assignment.getId(), "ASSIGNMENT",
                Map.of("orderId", order.getId().toString(),
                        "driverId", driver.getId().toString(),
                        "score", candidate.score(),
                        "distanceKm", candidate.distanceKm())));

        log.info("Driver assigned: orderId={}, driverId={}, score={}, distance={}km",
                order.getId(), driver.getId(), candidate.score(), candidate.distanceKm());

        return new DispatchResponse(
                assignment.getId(), order.getId(), driver.getId(),
                candidate.score(), candidate.distanceKm(), AssignmentStatus.OFFERED.name());
    }

    private DispatchResponse handleNoDriversFound(Order order) {
        log.warn("No nearby drivers found for order: orderId={}", order.getId());

        if (order.getRetryCount() < dispatchProperties.getMaxRetryAttempts()) {
            retryFailedDispatch(order.getId());
            return new DispatchResponse(null, order.getId(), null, 0, 0, "RETRY_SCHEDULED");
        } else {
            order.transitionTo(OrderStatus.FAILED);
            orderRepository.save(order);
            eventPublisher.publishEvent(DispatchEvent.of(
                    EventType.ORDER_FAILED, order.getId(), "ORDER",
                    Map.of("reason", "No drivers available after all retries")));
            return new DispatchResponse(null, order.getId(), null, 0, 0, "FAILED");
        }
    }

    private void updateGaugeMetrics() {
        try {
            Long pendingSize = redisTemplate.opsForList().size(PENDING_ORDERS_QUEUE);
            metricsService.setPendingOrdersCount(pendingSize != null ? pendingSize : 0);
            metricsService.setAvailableDriversCount(driverService.countAvailableDrivers());
        } catch (Exception e) {
            log.warn("Failed to update gauge metrics", e);
        }
    }
}
