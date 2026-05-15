package com.dispatch.engine.repository;

import com.dispatch.engine.model.entity.Driver;
import com.dispatch.engine.model.enums.DriverStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface DriverRepository extends JpaRepository<Driver, UUID> {

    @Query(value = """
            SELECT d.id, ST_Distance(d.location, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography) / 1000.0 as distance_km
            FROM drivers d
            WHERE d.status = 'AVAILABLE'
            AND ST_DWithin(d.location, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography, :radiusMeters)
            AND (:vehicleType IS NULL OR d.vehicle_type = :vehicleType)
            ORDER BY distance_km ASC
            LIMIT :limit
            """, nativeQuery = true)
    List<Object[]> findNearbyAvailableDrivers(
            @Param("lat") double lat,
            @Param("lng") double lng,
            @Param("radiusMeters") double radiusMeters,
            @Param("vehicleType") String vehicleType,
            @Param("limit") int limit);

    List<Driver> findByStatus(DriverStatus status);

    Optional<Driver> findByIdAndStatus(UUID id, DriverStatus status);

    @Modifying
    @Query(value = """
            UPDATE drivers
            SET location = ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography,
                last_heartbeat = NOW(),
                updated_at = NOW()
            WHERE id = :driverId
            """, nativeQuery = true)
    void updateLocation(
            @Param("driverId") UUID driverId,
            @Param("lat") double lat,
            @Param("lng") double lng);

    long countByStatus(DriverStatus status);
}
