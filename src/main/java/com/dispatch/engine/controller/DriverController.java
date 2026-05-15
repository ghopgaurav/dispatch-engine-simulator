package com.dispatch.engine.controller;

import com.dispatch.engine.model.dto.CreateDriverRequest;
import com.dispatch.engine.model.dto.DriverDTO;
import com.dispatch.engine.model.dto.DriverLocationUpdate;
import com.dispatch.engine.model.dto.NearbyDriverResult;
import com.dispatch.engine.model.enums.VehicleType;
import com.dispatch.engine.service.DriverService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/v1/drivers")
@RequiredArgsConstructor
public class DriverController {

    private final DriverService driverService;

    @PostMapping
    public ResponseEntity<DriverDTO> registerDriver(@RequestBody CreateDriverRequest request) {
        log.info("Registering driver: {}", request.name());
        DriverDTO driver = driverService.registerDriver(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(driver);
    }

    @GetMapping("/{id}")
    public ResponseEntity<DriverDTO> getDriver(@PathVariable UUID id) {
        return ResponseEntity.ok(driverService.getDriver(id));
    }

    @PutMapping("/{id}/location")
    public ResponseEntity<DriverDTO> updateLocation(@PathVariable UUID id,
                                                     @RequestBody DriverLocationUpdate update) {
        return ResponseEntity.ok(driverService.updateLocation(id, update));
    }

    @PutMapping("/{id}/online")
    public ResponseEntity<DriverDTO> goOnline(@PathVariable UUID id) {
        return ResponseEntity.ok(driverService.goOnline(id));
    }

    @PutMapping("/{id}/offline")
    public ResponseEntity<DriverDTO> goOffline(@PathVariable UUID id) {
        return ResponseEntity.ok(driverService.goOffline(id));
    }

    @GetMapping("/nearby")
    public ResponseEntity<List<NearbyDriverResult>> findNearby(
            @RequestParam double lat,
            @RequestParam double lng,
            @RequestParam(defaultValue = "5.0") double radiusKm,
            @RequestParam(required = false) String vehicleType,
            @RequestParam(defaultValue = "10") int limit) {
        return ResponseEntity.ok(driverService.findNearbyDrivers(lat, lng, radiusKm, vehicleType));
    }

    @GetMapping("/stats")
    public ResponseEntity<Map<String, Long>> getDriverStats() {
        return ResponseEntity.ok(driverService.getDriverStatsByStatus());
    }
}
