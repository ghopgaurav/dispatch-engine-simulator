package com.dispatch.engine.model.enums;

import java.util.EnumSet;
import java.util.Map;

public enum OrderStatus {
    PENDING, DISPATCHING, ASSIGNED, PICKED_UP, IN_TRANSIT, DELIVERED, CANCELLED, FAILED;

    private static final Map<OrderStatus, EnumSet<OrderStatus>> VALID_TRANSITIONS = Map.of(
            PENDING, EnumSet.of(DISPATCHING, CANCELLED),
            DISPATCHING, EnumSet.of(ASSIGNED, FAILED),
            ASSIGNED, EnumSet.of(PICKED_UP, CANCELLED, DISPATCHING),
            PICKED_UP, EnumSet.of(IN_TRANSIT),
            IN_TRANSIT, EnumSet.of(DELIVERED),
            DELIVERED, EnumSet.noneOf(OrderStatus.class),
            CANCELLED, EnumSet.noneOf(OrderStatus.class),
            FAILED, EnumSet.noneOf(OrderStatus.class)
    );

    public boolean canTransitionTo(OrderStatus next) {
        return VALID_TRANSITIONS.getOrDefault(this, EnumSet.noneOf(OrderStatus.class)).contains(next);
    }
}
