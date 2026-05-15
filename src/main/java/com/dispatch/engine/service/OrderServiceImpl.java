package com.dispatch.engine.service;

import com.dispatch.engine.config.DispatchProperties;
import com.dispatch.engine.exception.DispatchException;
import com.dispatch.engine.kafka.DispatchEventPublisher;
import com.dispatch.engine.model.dto.CreateOrderRequest;
import com.dispatch.engine.model.dto.OrderDTO;
import com.dispatch.engine.model.entity.Order;
import com.dispatch.engine.model.enums.EventType;
import com.dispatch.engine.model.enums.OrderStatus;
import com.dispatch.engine.model.event.DispatchEvent;
import com.dispatch.engine.repository.OrderRepository;
import com.dispatch.engine.service.cache.OrderCacheService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Slf4j
@Service
public class OrderServiceImpl implements OrderService {

    private final OrderRepository orderRepository;
    private final OrderCacheService orderCacheService;
    private final DispatchEventPublisher eventPublisher;
    private final DispatchProperties dispatchProperties;

    public OrderServiceImpl(OrderRepository orderRepository,
                            OrderCacheService orderCacheService,
                            DispatchEventPublisher eventPublisher,
                            DispatchProperties dispatchProperties) {
        this.orderRepository = orderRepository;
        this.orderCacheService = orderCacheService;
        this.eventPublisher = eventPublisher;
        this.dispatchProperties = dispatchProperties;
    }

    @Override
    @Transactional
    public OrderDTO createOrder(CreateOrderRequest request) {
        Order order = Order.builder()
                .customerId(request.customerId())
                .status(OrderStatus.PENDING)
                .pickupLatitude(request.pickupLatitude())
                .pickupLongitude(request.pickupLongitude())
                .dropoffLatitude(request.dropoffLatitude())
                .dropoffLongitude(request.dropoffLongitude())
                .pickupAddress(request.pickupAddress())
                .dropoffAddress(request.dropoffAddress())
                .vehicleTypeRequired(request.vehicleTypeRequired())
                .priority(request.priority())
                .build();

        order = orderRepository.save(order);

        orderRepository.updateLocations(order.getId(),
                request.pickupLatitude(), request.pickupLongitude(),
                request.dropoffLatitude(), request.dropoffLongitude());

        orderCacheService.cacheActiveOrder(order);
        orderCacheService.addToPendingQueue(order.getId(), order.getPriority());

        eventPublisher.publishEvent(DispatchEvent.of(
                EventType.ORDER_CREATED, order.getId(), "ORDER",
                Map.of("customerId", order.getCustomerId().toString(), "priority", order.getPriority())));

        log.info("Created order: id={}, customerId={}", order.getId(), order.getCustomerId());
        return toDTO(order);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderDTO getOrder(UUID orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> DispatchException.orderNotFound(orderId));
        return toDTO(order);
    }

    @Override
    @Transactional(readOnly = true)
    public Order getOrderEntity(UUID orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> DispatchException.orderNotFound(orderId));
    }

    @Override
    @Transactional
    public OrderDTO updateStatus(UUID orderId, OrderStatus newStatus) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> DispatchException.orderNotFound(orderId));

        OrderStatus currentStatus = order.getStatus();
        order.transitionTo(newStatus);

        if (newStatus == OrderStatus.DELIVERED) {
            order.setCompletedAt(Instant.now());
        }

        order = orderRepository.save(order);
        orderCacheService.cacheActiveOrder(order);

        EventType eventType = mapOrderStatusToEventType(newStatus);
        if (eventType != null) {
            eventPublisher.publishEvent(DispatchEvent.of(eventType, orderId, "ORDER",
                    Map.of("previousStatus", currentStatus.name(), "newStatus", newStatus.name())));
        }

        log.info("Order {} status changed: {} -> {}", orderId, currentStatus, newStatus);
        return toDTO(order);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> getPendingOrders(int batchSize) {
        List<UUID> cachedIds = orderCacheService.pollPendingOrders(batchSize);
        if (!cachedIds.isEmpty()) {
            return cachedIds.stream()
                    .map(id -> orderRepository.findById(id).orElse(null))
                    .filter(Objects::nonNull)
                    .toList();
        }
        return orderRepository.findPendingOrdersByPriority(OrderStatus.PENDING, PageRequest.of(0, batchSize));
    }

    @Override
    @Transactional
    public OrderDTO cancelOrder(UUID orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> DispatchException.orderNotFound(orderId));

        order.transitionTo(OrderStatus.CANCELLED);
        order = orderRepository.save(order);
        orderCacheService.removeFromPending(orderId);

        eventPublisher.publishEvent(DispatchEvent.of(
                EventType.ORDER_CANCELLED, orderId, "ORDER", Map.of()));

        log.info("Order cancelled: id={}", orderId);
        return toDTO(order);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Long> getOrderStatsByStatus() {
        Map<String, Long> stats = new LinkedHashMap<>();
        for (OrderStatus status : OrderStatus.values()) {
            stats.put(status.name(), orderRepository.countByStatus(status));
        }
        return stats;
    }

    private EventType mapOrderStatusToEventType(OrderStatus status) {
        return switch (status) {
            case DISPATCHING -> EventType.ORDER_DISPATCHING;
            case ASSIGNED -> EventType.ORDER_ASSIGNED;
            case PICKED_UP -> EventType.ORDER_PICKED_UP;
            case DELIVERED -> EventType.ORDER_DELIVERED;
            case CANCELLED -> EventType.ORDER_CANCELLED;
            case FAILED -> EventType.ORDER_FAILED;
            default -> null;
        };
    }

    private OrderDTO toDTO(Order order) {
        return OrderDTO.builder()
                .id(order.getId())
                .customerId(order.getCustomerId())
                .status(order.getStatus())
                .pickupLatitude(order.getPickupLatitude())
                .pickupLongitude(order.getPickupLongitude())
                .dropoffLatitude(order.getDropoffLatitude())
                .dropoffLongitude(order.getDropoffLongitude())
                .pickupAddress(order.getPickupAddress())
                .dropoffAddress(order.getDropoffAddress())
                .vehicleTypeRequired(null)
                .priority(order.getPriority())
                .retryCount(order.getRetryCount())
                .assignedDriverId(order.getAssignedDriverId())
                .estimatedPickupTimeSeconds(order.getEstimatedPickupTimeSeconds())
                .createdAt(order.getCreatedAt())
                .updatedAt(order.getUpdatedAt())
                .dispatchedAt(order.getDispatchedAt())
                .completedAt(order.getCompletedAt())
                .build();
    }
}
