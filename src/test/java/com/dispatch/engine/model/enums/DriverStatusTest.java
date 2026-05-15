package com.dispatch.engine.model.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DriverStatusTest {

    @Test
    @DisplayName("AVAILABLE can transition to ASSIGNED and OFFLINE")
    void availableTransitions() {
        assertThat(DriverStatus.AVAILABLE.canTransitionTo(DriverStatus.ASSIGNED)).isTrue();
        assertThat(DriverStatus.AVAILABLE.canTransitionTo(DriverStatus.OFFLINE)).isTrue();
        assertThat(DriverStatus.AVAILABLE.canTransitionTo(DriverStatus.BUSY)).isFalse();
        assertThat(DriverStatus.AVAILABLE.canTransitionTo(DriverStatus.EN_ROUTE)).isFalse();
    }

    @Test
    @DisplayName("ASSIGNED can transition to EN_ROUTE or back to AVAILABLE")
    void assignedTransitions() {
        assertThat(DriverStatus.ASSIGNED.canTransitionTo(DriverStatus.EN_ROUTE)).isTrue();
        assertThat(DriverStatus.ASSIGNED.canTransitionTo(DriverStatus.AVAILABLE)).isTrue();
        assertThat(DriverStatus.ASSIGNED.canTransitionTo(DriverStatus.OFFLINE)).isFalse();
    }

    @Test
    @DisplayName("EN_ROUTE can transition to BUSY or AVAILABLE")
    void enRouteTransitions() {
        assertThat(DriverStatus.EN_ROUTE.canTransitionTo(DriverStatus.BUSY)).isTrue();
        assertThat(DriverStatus.EN_ROUTE.canTransitionTo(DriverStatus.AVAILABLE)).isTrue();
        assertThat(DriverStatus.EN_ROUTE.canTransitionTo(DriverStatus.ASSIGNED)).isFalse();
    }

    @Test
    @DisplayName("BUSY can transition to AVAILABLE or OFFLINE")
    void busyTransitions() {
        assertThat(DriverStatus.BUSY.canTransitionTo(DriverStatus.AVAILABLE)).isTrue();
        assertThat(DriverStatus.BUSY.canTransitionTo(DriverStatus.OFFLINE)).isTrue();
        assertThat(DriverStatus.BUSY.canTransitionTo(DriverStatus.ASSIGNED)).isFalse();
    }

    @Test
    @DisplayName("OFFLINE can only transition to AVAILABLE")
    void offlineTransitions() {
        assertThat(DriverStatus.OFFLINE.canTransitionTo(DriverStatus.AVAILABLE)).isTrue();
        assertThat(DriverStatus.OFFLINE.canTransitionTo(DriverStatus.ASSIGNED)).isFalse();
        assertThat(DriverStatus.OFFLINE.canTransitionTo(DriverStatus.BUSY)).isFalse();
    }

    @Test
    @DisplayName("Self-transition is not allowed")
    void selfTransitionNotAllowed() {
        for (DriverStatus status : DriverStatus.values()) {
            assertThat(status.canTransitionTo(status)).isFalse();
        }
    }
}
