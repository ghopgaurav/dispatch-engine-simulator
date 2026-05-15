package com.dispatch.engine.service;

import com.dispatch.engine.config.DispatchProperties;
import com.dispatch.engine.exception.DispatchException;
import com.dispatch.engine.kafka.DispatchEventPublisher;
import com.dispatch.engine.model.dto.CreateDriverRequest;
import com.dispatch.engine.model.dto.DriverDTO;
import com.dispatch.engine.model.dto.DriverLocationUpdate;
import com.dispatch.engine.model.dto.NearbyDriverResult;
import com.dispatch.engine.model.entity.Driver;
import com.dispatch.engine.model.enums.DriverStatus;
import com.dispatch.engine.model.enums.EventType;
import com.dispatch.engine.model.enums.VehicleType;
import com.dispatch.engine.model.event.DispatchEvent;
import com.dispatch.engine.repository.DriverRepository;
import com.dispatch.engine.service.cache.DriverCacheService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Slf4j
@Service
public class DriverServiceImpl implements DriverService {

    private final DriverRepository driverRepository;
    private final DriverCacheService driverCacheService;
    private final DispatchEventPublisher eventPublisher;
    private final DispatchProperties dispatchProperties;

    public DriverServiceImpl(DriverRepository driverRepository,
                             DriverCacheService driverCacheService,
                             DispatchEventPublisher eventPublisher,
                             DispatchProperties dispatchProperties) {
        this.driverRepository = driverRepository;
        this.driverCacheService = driverCacheService;
        this.eventPublisher = eventPublisher;
        this.dispatchProperties = dispatchProperties;
    }

    @Override
    @Transactional
    public DriverDTO registerDriver(CreateDriverRequest request) {
        Driver driver = Driver.builder()
                .name(request.name())
                .vehicleType(request.vehicleType())
                .status(DriverStatus.AVAILABLE)
                .build();

        driver = driverRepository.save(driver);
        driverRepository.updateLocation(driver.getId(), request.latitude(), request.longitude());

        driver.setLatitude(request.latitude());
        driver.setLongitude(request.longitude());

        driverCacheService.cacheDriverLocation(driver.getId(), request.latitude(), request.longitude());
        driverCacheService.cacheDriverStatus(driver.getId(), DriverStatus.AVAILABLE);

        log.info("Registered driver: id={}, name={}", driver.getId(), driver.getName());
        return toDTO(driver);
    }

    @Override
    @Transactional
    public DriverDTO updateLocation(UUID driverId, DriverLocationUpdate update) {
        Driver driver = driverRepository.findById(driverId)
                .orElseThrow(() -> DispatchException.driverNotFound(driverId));

        driverRepository.updateLocation(driverId, update.latitude(), update.longitude());
        driverCacheService.cacheDriverLocation(driverId, update.latitude(), update.longitude());

        driver.setLatitude(update.latitude());
        driver.setLongitude(update.longitude());

        eventPublisher.publishEvent(DispatchEvent.of(
                EventType.DRIVER_LOCATION_UPDATE, driverId, "DRIVER",
                Map.of("lat", update.latitude(), "lng", update.longitude())));

        log.debug("Updated location for driver {}: lat={}, lng={}", driverId, update.latitude(), update.longitude());
        return toDTO(driver);
    }

    @Override
    @Transactional
    public DriverDTO updateStatus(UUID driverId, DriverStatus newStatus) {
        Driver driver = driverRepository.findById(driverId)
                .orElseThrow(() -> DispatchException.driverNotFound(driverId));

        DriverStatus currentStatus = driver.getStatus();
        driver.transitionTo(newStatus);
        driver = driverRepository.save(driver);

        driverCacheService.cacheDriverStatus(driverId, newStatus);
        if (newStatus != DriverStatus.AVAILABLE) {
            driverCacheService.removeDriverFromAvailable(driverId);
        }

        EventType eventType = switch (newStatus) {
            case AVAILABLE -> EventType.DRIVER_AVAILABLE;
            case ASSIGNED -> EventType.DRIVER_ASSIGNED;
            case OFFLINE -> EventType.DRIVER_OFFLINE;
            default -> null;
        };
        if (eventType != null) {
            eventPublisher.publishEvent(DispatchEvent.of(eventType, driverId, "DRIVER",
                    Map.of("previousStatus", currentStatus.name(), "newStatus", newStatus.name())));
        }

        log.info("Driver {} status changed: {} -> {}", driverId, currentStatus, newStatus);
        return toDTO(driver);
    }

    @Override
    @Transactional(readOnly = true)
    public List<NearbyDriverResult> findNearbyDrivers(double lat, double lng, double radiusKm,
                                                       String vehicleType) {
        int limit = 20;
        var cached = driverCacheService.findNearbyDrivers(lat, lng, radiusKm, limit);
        if (!cached.isEmpty()) {
            log.debug("Found {} nearby drivers from Redis cache", cached.size());
            return cached.stream()
                    .map(c -> {
                        Driver d = driverRepository.findById(c.driverId()).orElse(null);
                        if (d == null) return null;
                        return new NearbyDriverResult(c.driverId(), c.distanceKm(),
                                d.getRatingAsDouble(), d.getVehicleType(), 0.0);
                    })
                    .filter(Objects::nonNull)
                    .toList();
        }

        log.debug("Redis cache miss, falling back to PostGIS query");
        double radiusMeters = radiusKm * 1000.0;
        List<Object[]> rows = driverRepository.findNearbyAvailableDrivers(
                lat, lng, radiusMeters, vehicleType, limit);

        return rows.stream()
                .map(row -> {
                    UUID driverId = (UUID) row[0];
                    double distanceKm = ((Number) row[1]).doubleValue();
                    Driver d = driverRepository.findById(driverId).orElse(null);
                    double rating = d != null ? d.getRatingAsDouble() : 5.0;
                    VehicleType vType = d != null ? d.getVehicleType() : VehicleType.SEDAN;
                    return new NearbyDriverResult(driverId, distanceKm, rating, vType, 0.0);
                })
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public DriverDTO getDriver(UUID driverId) {
        Driver driver = driverRepository.findById(driverId)
                .orElseThrow(() -> DispatchException.driverNotFound(driverId));
        return toDTO(driver);
    }

    @Override
    @Transactional(readOnly = true)
    public Driver getDriverEntity(UUID driverId) {
        return driverRepository.findById(driverId)
                .orElseThrow(() -> DispatchException.driverNotFound(driverId));
    }

    @Override
    @Transactional
    public DriverDTO goOnline(UUID driverId) {
        return updateStatus(driverId, DriverStatus.AVAILABLE);
    }

    @Override
    @Transactional
    public DriverDTO goOffline(UUID driverId) {
        return updateStatus(driverId, DriverStatus.OFFLINE);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Long> getDriverStatsByStatus() {
        Map<String, Long> stats = new LinkedHashMap<>();
        for (DriverStatus status : DriverStatus.values()) {
            stats.put(status.name(), driverRepository.countByStatus(status));
        }
        return stats;
    }

    @Override
    @Transactional(readOnly = true)
    public long countAvailableDrivers() {
        return driverRepository.countByStatus(DriverStatus.AVAILABLE);
    }

    private DriverDTO toDTO(Driver driver) {
        return DriverDTO.builder()
                .id(driver.getId())
                .name(driver.getName())
                .status(driver.getStatus())
                .latitude(driver.getLatitude())
                .longitude(driver.getLongitude())
                .vehicleType(driver.getVehicleType())
                .rating(driver.getRatingAsDouble())
                .currentOrderId(driver.getCurrentOrderId())
                .lastHeartbeat(driver.getLastHeartbeat())
                .createdAt(driver.getCreatedAt())
                .updatedAt(driver.getUpdatedAt())
                .build();
    }
}
