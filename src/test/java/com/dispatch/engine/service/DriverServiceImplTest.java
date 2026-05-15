package com.dispatch.engine.service;

import com.dispatch.engine.config.DispatchProperties;
import com.dispatch.engine.exception.DispatchException;
import com.dispatch.engine.kafka.DispatchEventPublisher;
import com.dispatch.engine.model.dto.CreateDriverRequest;
import com.dispatch.engine.model.dto.DriverDTO;
import com.dispatch.engine.model.dto.DriverLocationUpdate;
import com.dispatch.engine.model.entity.Driver;
import com.dispatch.engine.model.enums.DriverStatus;
import com.dispatch.engine.model.enums.VehicleType;
import com.dispatch.engine.repository.DriverRepository;
import com.dispatch.engine.service.cache.DriverCacheService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DriverServiceImplTest {

    @Mock private DriverRepository driverRepository;
    @Mock private DriverCacheService driverCacheService;
    @Mock private DispatchEventPublisher eventPublisher;

    private DriverServiceImpl driverService;

    @BeforeEach
    void setUp() {
        DispatchProperties props = new DispatchProperties();
        driverService = new DriverServiceImpl(driverRepository, driverCacheService, eventPublisher, props);
    }

    @Test
    @DisplayName("registerDriver creates driver and caches location")
    void registerDriver() {
        CreateDriverRequest request = new CreateDriverRequest("TestDriver", VehicleType.SEDAN, 40.71, -74.00);
        Driver saved = Driver.builder()
                .id(UUID.randomUUID()).name("TestDriver").status(DriverStatus.AVAILABLE)
                .vehicleType(VehicleType.SEDAN).rating(new BigDecimal("5.00"))
                .createdAt(Instant.now()).updatedAt(Instant.now()).build();

        when(driverRepository.save(any(Driver.class))).thenReturn(saved);

        DriverDTO result = driverService.registerDriver(request);

        assertThat(result.name()).isEqualTo("TestDriver");
        assertThat(result.status()).isEqualTo(DriverStatus.AVAILABLE);
        verify(driverRepository).updateLocation(saved.getId(), 40.71, -74.00);
        verify(driverCacheService).cacheDriverLocation(saved.getId(), 40.71, -74.00);
        verify(driverCacheService).cacheDriverStatus(saved.getId(), DriverStatus.AVAILABLE);
    }

    @Test
    @DisplayName("updateLocation updates DB and cache")
    void updateLocation() {
        UUID driverId = UUID.randomUUID();
        Driver driver = Driver.builder()
                .id(driverId).name("D1").status(DriverStatus.AVAILABLE)
                .vehicleType(VehicleType.SEDAN).rating(new BigDecimal("4.50")).build();

        when(driverRepository.findById(driverId)).thenReturn(Optional.of(driver));

        DriverLocationUpdate update = new DriverLocationUpdate(driverId, 40.72, -74.01, Instant.now());
        DriverDTO result = driverService.updateLocation(driverId, update);

        assertThat(result).isNotNull();
        verify(driverRepository).updateLocation(driverId, 40.72, -74.01);
        verify(driverCacheService).cacheDriverLocation(driverId, 40.72, -74.01);
    }

    @Test
    @DisplayName("Valid status transition succeeds")
    void validStatusTransition() {
        UUID driverId = UUID.randomUUID();
        Driver driver = Driver.builder()
                .id(driverId).name("D1").status(DriverStatus.AVAILABLE)
                .vehicleType(VehicleType.SEDAN).rating(new BigDecimal("5.00")).build();

        when(driverRepository.findById(driverId)).thenReturn(Optional.of(driver));
        when(driverRepository.save(any())).thenReturn(driver);

        DriverDTO result = driverService.updateStatus(driverId, DriverStatus.ASSIGNED);

        assertThat(result).isNotNull();
        verify(driverCacheService).removeDriverFromAvailable(driverId);
    }

    @Test
    @DisplayName("Invalid status transition throws exception")
    void invalidStatusTransition() {
        UUID driverId = UUID.randomUUID();
        Driver driver = Driver.builder()
                .id(driverId).name("D1").status(DriverStatus.AVAILABLE)
                .vehicleType(VehicleType.SEDAN).rating(new BigDecimal("5.00")).build();

        when(driverRepository.findById(driverId)).thenReturn(Optional.of(driver));

        assertThatThrownBy(() -> driverService.updateStatus(driverId, DriverStatus.BUSY))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("getDriver throws DispatchException for unknown driver")
    void getDriverNotFound() {
        UUID driverId = UUID.randomUUID();
        when(driverRepository.findById(driverId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> driverService.getDriver(driverId))
                .isInstanceOf(DispatchException.class);
    }
}
