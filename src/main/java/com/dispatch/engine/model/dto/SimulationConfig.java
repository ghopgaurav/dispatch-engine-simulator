package com.dispatch.engine.model.dto;

public record SimulationConfig(
        int numberOfDrivers,
        int numberOfOrders,
        int ordersPerSecond,
        double centerLatitude,
        double centerLongitude,
        double areaRadiusKm,
        int durationSeconds,
        double driverAcceptRate,
        boolean enableBurstyLoad
) {
    public SimulationConfig {
        if (numberOfDrivers <= 0) numberOfDrivers = 500;
        if (numberOfOrders <= 0) numberOfOrders = 5000;
        if (ordersPerSecond <= 0) ordersPerSecond = 100;
        if (centerLatitude == 0.0) centerLatitude = 40.7128;
        if (centerLongitude == 0.0) centerLongitude = -74.0060;
        if (areaRadiusKm <= 0.0) areaRadiusKm = 15.0;
        if (durationSeconds <= 0) durationSeconds = 60;
        if (driverAcceptRate <= 0.0 || driverAcceptRate > 1.0) driverAcceptRate = 0.85;
    }

    public static SimulationConfig defaults() {
        return new SimulationConfig(500, 5000, 100, 40.7128, -74.0060, 15.0, 60, 0.85, true);
    }
}
