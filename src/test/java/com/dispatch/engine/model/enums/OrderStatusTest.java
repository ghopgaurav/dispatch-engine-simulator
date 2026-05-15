package com.dispatch.engine.model.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OrderStatusTest {

    @Test
    @DisplayName("PENDING can transition to DISPATCHING or CANCELLED")
    void pendingTransitions() {
        assertThat(OrderStatus.PENDING.canTransitionTo(OrderStatus.DISPATCHING)).isTrue();
        assertThat(OrderStatus.PENDING.canTransitionTo(OrderStatus.CANCELLED)).isTrue();
        assertThat(OrderStatus.PENDING.canTransitionTo(OrderStatus.ASSIGNED)).isFalse();
        assertThat(OrderStatus.PENDING.canTransitionTo(OrderStatus.DELIVERED)).isFalse();
    }

    @Test
    @DisplayName("DISPATCHING can transition to ASSIGNED or FAILED")
    void dispatchingTransitions() {
        assertThat(OrderStatus.DISPATCHING.canTransitionTo(OrderStatus.ASSIGNED)).isTrue();
        assertThat(OrderStatus.DISPATCHING.canTransitionTo(OrderStatus.FAILED)).isTrue();
        assertThat(OrderStatus.DISPATCHING.canTransitionTo(OrderStatus.PENDING)).isFalse();
    }

    @Test
    @DisplayName("ASSIGNED can transition to PICKED_UP, CANCELLED, or DISPATCHING (retry)")
    void assignedTransitions() {
        assertThat(OrderStatus.ASSIGNED.canTransitionTo(OrderStatus.PICKED_UP)).isTrue();
        assertThat(OrderStatus.ASSIGNED.canTransitionTo(OrderStatus.CANCELLED)).isTrue();
        assertThat(OrderStatus.ASSIGNED.canTransitionTo(OrderStatus.DISPATCHING)).isTrue();
        assertThat(OrderStatus.ASSIGNED.canTransitionTo(OrderStatus.DELIVERED)).isFalse();
    }

    @Test
    @DisplayName("Terminal states have no valid transitions")
    void terminalStates() {
        for (OrderStatus target : OrderStatus.values()) {
            assertThat(OrderStatus.DELIVERED.canTransitionTo(target)).isFalse();
            assertThat(OrderStatus.CANCELLED.canTransitionTo(target)).isFalse();
            assertThat(OrderStatus.FAILED.canTransitionTo(target)).isFalse();
        }
    }

    @Test
    @DisplayName("Full happy path: PENDING -> DISPATCHING -> ASSIGNED -> PICKED_UP -> IN_TRANSIT -> DELIVERED")
    void happyPathTransitions() {
        assertThat(OrderStatus.PENDING.canTransitionTo(OrderStatus.DISPATCHING)).isTrue();
        assertThat(OrderStatus.DISPATCHING.canTransitionTo(OrderStatus.ASSIGNED)).isTrue();
        assertThat(OrderStatus.ASSIGNED.canTransitionTo(OrderStatus.PICKED_UP)).isTrue();
        assertThat(OrderStatus.PICKED_UP.canTransitionTo(OrderStatus.IN_TRANSIT)).isTrue();
        assertThat(OrderStatus.IN_TRANSIT.canTransitionTo(OrderStatus.DELIVERED)).isTrue();
    }
}
