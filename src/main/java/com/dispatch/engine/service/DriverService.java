package com.dispatch.engine.service;

import com.dispatch.engine.model.dto.CreateDriverRequest;
import com.dispatch.engine.model.dto.DriverDTO;
import com.dispatch.engine.model.dto.DriverLocationUpdate;
import com.dispatch.engine.model.dto.NearbyDriverResult;
import com.dispatch.engine.model.entity.Driver;
import com.dispatch.engine.model.enums.DriverStatus;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface DriverService {

    DriverDTO registerDriver(CreateDriverRequest request);

    DriverDTO updateLocation(UUID driverId, DriverLocationUpdate update);

    DriverDTO updateStatus(UUID driverId, DriverStatus newStatus);

    List<NearbyDriverResult> findNearbyDrivers(double lat, double lng, double radiusKm,
                                                String vehicleType);

    DriverDTO getDriver(UUID driverId);

    Driver getDriverEntity(UUID driverId);

    DriverDTO goOnline(UUID driverId);

    DriverDTO goOffline(UUID driverId);

    Map<String, Long> getDriverStatsByStatus();

    long countAvailableDrivers();
}
