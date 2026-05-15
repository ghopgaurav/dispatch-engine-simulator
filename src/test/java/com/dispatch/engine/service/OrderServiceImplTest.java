package com.dispatch.engine.service;

import com.dispatch.engine.config.DispatchProperties;
import com.dispatch.engine.exception.DispatchException;
import com.dispatch.engine.kafka.DispatchEventPublisher;
import com.dispatch.engine.model.dto.CreateOrderRequest;
import com.dispatch.engine.model.dto.OrderDTO;
import com.dispatch.engine.model.entity.Order;
import com.dispatch.engine.model.enums.OrderStatus;
import com.dispatch.engine.repository.OrderRepository;
import com.dispatch.engine.service.cache.OrderCacheService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceImplTest {

    @Mock private OrderRepository orderRepository;
    @Mock private OrderCacheService orderCacheService;
    @Mock private DispatchEventPublisher eventPublisher;

    private OrderServiceImpl orderService;

    @BeforeEach
    void setUp() {
        DispatchProperties props = new DispatchProperties();
        props.setMaxRetryAttempts(3);
        orderService = new OrderServiceImpl(orderRepository, orderCacheService, eventPublisher, props);
    }

    @Test
    @DisplayName("createOrder saves order, caches it, and adds to pending queue")
    void createOrder() {
        CreateOrderRequest request = new CreateOrderRequest(
                UUID.randomUUID(), 40.71, -74.00, "Pickup", 40.73, -73.99, "Dropoff", null, 1);

        Order saved = Order.builder()
                .id(UUID.randomUUID()).customerId(request.customerId()).status(OrderStatus.PENDING)
                .pickupLatitude(40.71).pickupLongitude(-74.00).priority(1).retryCount(0)
                .createdAt(Instant.now()).updatedAt(Instant.now()).build();

        when(orderRepository.save(any(Order.class))).thenReturn(saved);

        OrderDTO result = orderService.createOrder(request);

        assertThat(result.status()).isEqualTo(OrderStatus.PENDING);
        assertThat(result.priority()).isEqualTo(1);
        verify(orderCacheService).cacheActiveOrder(any(Order.class));
        verify(orderCacheService).addToPendingQueue(saved.getId(), 1);
        verify(orderRepository).updateLocations(eq(saved.getId()), anyDouble(), anyDouble(), anyDouble(), anyDouble());
    }

    @Test
    @DisplayName("cancelOrder transitions PENDING -> CANCELLED")
    void cancelOrder() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId).customerId(UUID.randomUUID()).status(OrderStatus.PENDING)
                .priority(0).retryCount(0).build();

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenReturn(order);

        OrderDTO result = orderService.cancelOrder(orderId);

        assertThat(result).isNotNull();
        verify(orderCacheService).removeFromPending(orderId);
    }

    @Test
    @DisplayName("getOrder throws DispatchException for unknown order")
    void getOrderNotFound() {
        UUID orderId = UUID.randomUUID();
        when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.getOrder(orderId))
                .isInstanceOf(DispatchException.class);
    }

    @Test
    @DisplayName("updateStatus validates transition and publishes event")
    void updateStatusValid() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId).customerId(UUID.randomUUID()).status(OrderStatus.PENDING)
                .priority(0).retryCount(0).build();

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenReturn(order);

        OrderDTO result = orderService.updateStatus(orderId, OrderStatus.DISPATCHING);

        assertThat(result).isNotNull();
        verify(eventPublisher).publishEvent(any());
    }

    @Test
    @DisplayName("Invalid status transition throws IllegalStateException")
    void invalidStatusTransition() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId).customerId(UUID.randomUUID()).status(OrderStatus.PENDING)
                .priority(0).retryCount(0).build();

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateStatus(orderId, OrderStatus.DELIVERED))
                .isInstanceOf(IllegalStateException.class);
    }
}
