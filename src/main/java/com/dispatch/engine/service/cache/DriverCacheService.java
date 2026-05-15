package com.dispatch.engine.service.cache;

import com.dispatch.engine.model.dto.DriverLocationCache;
import com.dispatch.engine.model.enums.DriverStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.geo.*;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
public class DriverCacheService {

    private static final String GEO_KEY = "available-drivers";
    private static final String LOCATION_KEY_PREFIX = "driver:location:";
    private static final String STATUS_KEY_PREFIX = "driver:status:";
    private static final Duration STATUS_TTL = Duration.ofMinutes(5);

    private final RedisTemplate<String, Object> redisTemplate;

    public DriverCacheService(RedisTemplate<String, Object> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public void cacheDriverLocation(UUID driverId, double lat, double lng) {
        try {
            redisTemplate.opsForGeo().add(GEO_KEY, new Point(lng, lat), driverId.toString());

            String locationKey = LOCATION_KEY_PREFIX + driverId;
            redisTemplate.opsForHash().put(locationKey, "lat", String.valueOf(lat));
            redisTemplate.opsForHash().put(locationKey, "lng", String.valueOf(lng));
            redisTemplate.expire(locationKey, STATUS_TTL);

            log.debug("Cached driver location: driverId={}, lat={}, lng={}", driverId, lat, lng);
        } catch (Exception e) {
            log.warn("Failed to cache driver location for {}: {}", driverId, e.getMessage());
        }
    }

    public void removeDriverFromAvailable(UUID driverId) {
        try {
            redisTemplate.opsForZSet().remove(GEO_KEY, driverId.toString());
            log.debug("Removed driver from available set: {}", driverId);
        } catch (Exception e) {
            log.warn("Failed to remove driver {} from available set: {}", driverId, e.getMessage());
        }
    }

    public List<DriverLocationCache> findNearbyDrivers(double lat, double lng, double radiusKm, int limit) {
        try {
            Circle within = new Circle(new Point(lng, lat), new Distance(radiusKm, Metrics.KILOMETERS));

            RedisGeoCommands.GeoRadiusCommandArgs args = RedisGeoCommands.GeoRadiusCommandArgs
                    .newGeoRadiusArgs()
                    .includeDistance()
                    .sortAscending()
                    .limit(limit);

            GeoResults<RedisGeoCommands.GeoLocation<Object>> results =
                    redisTemplate.opsForGeo().radius(GEO_KEY, within, args);

            if (results == null) {
                return Collections.emptyList();
            }

            return results.getContent().stream()
                    .map(result -> new DriverLocationCache(
                            UUID.fromString(result.getContent().getName().toString()),
                            result.getDistance().in(Metrics.KILOMETERS).getValue()))
                    .toList();
        } catch (Exception e) {
            log.warn("Redis GEO query failed, falling back to DB: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    public void cacheDriverStatus(UUID driverId, DriverStatus status) {
        try {
            String key = STATUS_KEY_PREFIX + driverId;
            redisTemplate.opsForValue().set(key, status.name(), STATUS_TTL);
            log.debug("Cached driver status: driverId={}, status={}", driverId, status);
        } catch (Exception e) {
            log.warn("Failed to cache driver status for {}: {}", driverId, e.getMessage());
        }
    }

    public DriverStatus getDriverStatus(UUID driverId) {
        try {
            String key = STATUS_KEY_PREFIX + driverId;
            Object value = redisTemplate.opsForValue().get(key);
            if (value != null) {
                return DriverStatus.valueOf(value.toString());
            }
        } catch (Exception e) {
            log.warn("Failed to get cached driver status for {}: {}", driverId, e.getMessage());
        }
        return null;
    }

    public long getCachedDriverCount() {
        try {
            Long count = redisTemplate.opsForZSet().zCard(GEO_KEY);
            return count != null ? count : 0;
        } catch (Exception e) {
            log.warn("Failed to get cached driver count: {}", e.getMessage());
            return 0;
        }
    }
}
