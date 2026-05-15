package com.dispatch.engine.service;

import com.dispatch.engine.model.dto.CreateOrderRequest;
import com.dispatch.engine.model.dto.OrderDTO;
import com.dispatch.engine.model.entity.Order;
import com.dispatch.engine.model.enums.OrderStatus;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface OrderService {

    OrderDTO createOrder(CreateOrderRequest request);

    OrderDTO getOrder(UUID orderId);

    Order getOrderEntity(UUID orderId);

    OrderDTO updateStatus(UUID orderId, OrderStatus newStatus);

    List<Order> getPendingOrders(int batchSize);

    OrderDTO cancelOrder(UUID orderId);

    Map<String, Long> getOrderStatsByStatus();
}
