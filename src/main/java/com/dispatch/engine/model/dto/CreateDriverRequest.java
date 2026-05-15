package com.dispatch.engine.model.dto;

import com.dispatch.engine.model.enums.VehicleType;

public record CreateDriverRequest(
        String name,
        VehicleType vehicleType,
        double latitude,
        double longitude
) {}
