package com.dispatch.engine.model.dto;

import java.util.UUID;

public record CreateOrderRequest(
        UUID customerId,
        double pickupLatitude,
        double pickupLongitude,
        String pickupAddress,
        double dropoffLatitude,
        double dropoffLongitude,
        String dropoffAddress,
        String vehicleTypeRequired,
        int priority
) {}
