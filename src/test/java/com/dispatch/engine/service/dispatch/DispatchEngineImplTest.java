package com.dispatch.engine.service.dispatch;

import com.dispatch.engine.config.DispatchProperties;
import com.dispatch.engine.kafka.DispatchEventPublisher;
import com.dispatch.engine.model.dto.DispatchResponse;
import com.dispatch.engine.model.dto.NearbyDriverResult;
import com.dispatch.engine.model.entity.DispatchAssignment;
import com.dispatch.engine.model.entity.Driver;
import com.dispatch.engine.model.entity.Order;
import com.dispatch.engine.model.enums.*;
import com.dispatch.engine.repository.DispatchAssignmentRepository;
import com.dispatch.engine.repository.DriverRepository;
import com.dispatch.engine.repository.OrderRepository;
import com.dispatch.engine.service.DriverService;
import com.dispatch.engine.service.metrics.DispatchMetricsService;
import com.dispatch.engine.service.scoring.ProximityScorer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.RedisTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DispatchEngineImplTest {

    @Mock private OrderRepository orderRepository;
    @Mock private DriverRepository driverRepository;
    @Mock private DispatchAssignmentRepository assignmentRepository;
    @Mock private DriverService driverService;
    @Mock private ProximityScorer proximityScorer;
    @Mock private DispatchEventPublisher eventPublisher;
    @Mock private DispatchMetricsService metricsService;
    @Mock private RedisTemplate<String, Object> redisTemplate;
    @Mock private ListOperations<String, Object> listOperations;

    private DispatchEngineImpl dispatchEngine;
    private DispatchProperties props;

    @BeforeEach
    void setUp() {
        props = new DispatchProperties();
        props.setSearchRadiusKm(5.0);
        props.setMaxRetryAttempts(3);
        props.setBatchSize(10);
        props.setAssignmentTimeoutSeconds(30);

        dispatchEngine = new DispatchEngineImpl(
                orderRepository, driverRepository, assignmentRepository,
                driverService, proximityScorer, eventPublisher,
                metricsService, props, redisTemplate);
    }

    @Test
    @DisplayName("Successful dispatch assigns driver and returns OFFERED response")
    void successfulDispatch() {
        UUID orderId = UUID.randomUUID();
        UUID driverId = UUID.randomUUID();

        Order order = Order.builder()
                .id(orderId).customerId(UUID.randomUUID()).status(OrderStatus.PENDING)
                .pickupLatitude(40.7128).pickupLongitude(-74.006).priority(1).retryCount(0).build();

        Driver driver = Driver.builder()
                .id(driverId).name("Driver1").status(DriverStatus.AVAILABLE)
                .vehicleType(VehicleType.SEDAN).rating(new BigDecimal("4.50")).build();

        NearbyDriverResult candidate = new NearbyDriverResult(driverId, 1.5, 4.5, VehicleType.SEDAN, 0.0);
        NearbyDriverResult scored = new NearbyDriverResult(driverId, 1.5, 4.5, VehicleType.SEDAN, 0.78);

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(driverService.findNearbyDrivers(anyDouble(), anyDouble(), anyDouble(), any())).thenReturn(List.of(candidate));
        when(proximityScorer.rankDrivers(anyList(), anyInt(), anyDouble())).thenReturn(List.of(scored));
        when(driverService.getDriverEntity(driverId)).thenReturn(driver);
        when(assignmentRepository.save(any())).thenAnswer(inv -> {
            DispatchAssignment a = inv.getArgument(0);
            a.setId(UUID.randomUUID());
            return a;
        });
        when(driverRepository.save(any())).thenReturn(driver);
        when(orderRepository.save(any())).thenReturn(order);

        DispatchResponse response = dispatchEngine.dispatchOrder(orderId);

        assertThat(response).isNotNull();
        assertThat(response.status()).isEqualTo("OFFERED");
        assertThat(response.driverId()).isEqualTo(driverId);
        assertThat(response.orderId()).isEqualTo(orderId);
        verify(metricsService).recordDispatch(eq(true), anyLong());
    }

    @Test
    @DisplayName("No drivers found triggers retry when under max retries")
    void noDriversTriggersRetry() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId).customerId(UUID.randomUUID()).status(OrderStatus.PENDING)
                .pickupLatitude(40.7128).pickupLongitude(-74.006).priority(0).retryCount(0).build();

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(driverService.findNearbyDrivers(anyDouble(), anyDouble(), anyDouble(), any())).thenReturn(List.of());
        when(orderRepository.save(any())).thenReturn(order);
        when(redisTemplate.opsForList()).thenReturn(listOperations);

        DispatchResponse response = dispatchEngine.dispatchOrder(orderId);

        assertThat(response.status()).isEqualTo("RETRY_SCHEDULED");
        verify(metricsService).recordRetry();
    }

    @Test
    @DisplayName("Max retries exceeded returns FAILED")
    void maxRetriesExceeded() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId).customerId(UUID.randomUUID()).status(OrderStatus.DISPATCHING)
                .pickupLatitude(40.7128).pickupLongitude(-74.006).priority(0).retryCount(3).build();

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(driverService.findNearbyDrivers(anyDouble(), anyDouble(), anyDouble(), any())).thenReturn(List.of());
        when(orderRepository.save(any())).thenReturn(order);

        DispatchResponse response = dispatchEngine.dispatchOrder(orderId);

        assertThat(response.status()).isEqualTo("FAILED");
    }

    @Test
    @DisplayName("Metrics are recorded for every dispatch attempt")
    void metricsAlwaysRecorded() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId).customerId(UUID.randomUUID()).status(OrderStatus.PENDING)
                .pickupLatitude(40.7128).pickupLongitude(-74.006).priority(0).retryCount(5).build();

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(driverService.findNearbyDrivers(anyDouble(), anyDouble(), anyDouble(), any())).thenReturn(List.of());
        when(orderRepository.save(any())).thenReturn(order);

        dispatchEngine.dispatchOrder(orderId);

        verify(metricsService).recordDispatch(anyBoolean(), anyLong());
        verify(eventPublisher).publishMetric(eq("dispatch_latency"), anyMap());
    }
}
