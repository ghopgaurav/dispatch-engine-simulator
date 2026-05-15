package com.dispatch.engine.model.enums;

import java.util.EnumSet;
import java.util.Map;

public enum DriverStatus {
    AVAILABLE, ASSIGNED, EN_ROUTE, BUSY, OFFLINE;

    private static final Map<DriverStatus, EnumSet<DriverStatus>> VALID_TRANSITIONS = Map.of(
            AVAILABLE, EnumSet.of(ASSIGNED, OFFLINE),
            ASSIGNED, EnumSet.of(EN_ROUTE, AVAILABLE),
            EN_ROUTE, EnumSet.of(BUSY, AVAILABLE),
            BUSY, EnumSet.of(AVAILABLE, OFFLINE),
            OFFLINE, EnumSet.of(AVAILABLE)
    );

    public boolean canTransitionTo(DriverStatus next) {
        return VALID_TRANSITIONS.getOrDefault(this, EnumSet.noneOf(DriverStatus.class)).contains(next);
    }
}
