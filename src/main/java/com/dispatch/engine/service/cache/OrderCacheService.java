package com.dispatch.engine.service.cache;

import com.dispatch.engine.model.entity.Order;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.*;

@Slf4j
@Service
public class OrderCacheService {

    private static final String ACTIVE_ORDER_KEY_PREFIX = "order:active:";
    private static final String PENDING_QUEUE_KEY = "orders:pending";
    private static final Duration ACTIVE_ORDER_TTL = Duration.ofMinutes(30);

    private final RedisTemplate<String, Object> redisTemplate;

    public OrderCacheService(RedisTemplate<String, Object> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public void cacheActiveOrder(Order order) {
        try {
            String key = ACTIVE_ORDER_KEY_PREFIX + order.getId();
            Map<String, String> hash = new HashMap<>();
            hash.put("id", order.getId().toString());
            hash.put("status", order.getStatus().name());
            hash.put("customerId", order.getCustomerId().toString());
            hash.put("priority", String.valueOf(order.getPriority()));
            if (order.getAssignedDriverId() != null) {
                hash.put("assignedDriverId", order.getAssignedDriverId().toString());
            }
            if (order.getVehicleTypeRequired() != null) {
                hash.put("vehicleTypeRequired", order.getVehicleTypeRequired());
            }
            redisTemplate.opsForHash().putAll(key, hash);
            redisTemplate.expire(key, ACTIVE_ORDER_TTL);
            log.debug("Cached active order: {}", order.getId());
        } catch (Exception e) {
            log.warn("Failed to cache active order {}: {}", order.getId(), e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    public Map<String, String> getActiveOrder(UUID orderId) {
        try {
            String key = ACTIVE_ORDER_KEY_PREFIX + orderId;
            Map<Object, Object> entries = redisTemplate.opsForHash().entries(key);
            if (entries.isEmpty()) {
                return null;
            }
            Map<String, String> result = new HashMap<>();
            entries.forEach((k, v) -> result.put(k.toString(), v.toString()));
            return result;
        } catch (Exception e) {
            log.warn("Failed to get cached order {}: {}", orderId, e.getMessage());
            return null;
        }
    }

    public void addToPendingQueue(UUID orderId, int priority) {
        try {
            redisTemplate.opsForZSet().add(PENDING_QUEUE_KEY, orderId.toString(), priority);
            log.debug("Added order {} to pending queue with priority {}", orderId, priority);
        } catch (Exception e) {
            log.warn("Failed to add order {} to pending queue: {}", orderId, e.getMessage());
        }
    }

    public List<UUID> pollPendingOrders(int batchSize) {
        try {
            Set<Object> members = redisTemplate.opsForZSet()
                    .reverseRange(PENDING_QUEUE_KEY, 0, batchSize - 1L);

            if (members == null || members.isEmpty()) {
                return Collections.emptyList();
            }

            List<UUID> orderIds = members.stream()
                    .map(m -> UUID.fromString(m.toString()))
                    .toList();

            redisTemplate.opsForZSet().remove(PENDING_QUEUE_KEY,
                    members.toArray(new Object[0]));

            log.debug("Polled {} orders from pending queue", orderIds.size());
            return orderIds;
        } catch (Exception e) {
            log.warn("Failed to poll pending orders: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    public void removeFromPending(UUID orderId) {
        try {
            redisTemplate.opsForZSet().remove(PENDING_QUEUE_KEY, orderId.toString());
            log.debug("Removed order {} from pending queue", orderId);
        } catch (Exception e) {
            log.warn("Failed to remove order {} from pending queue: {}", orderId, e.getMessage());
        }
    }

    public long getPendingOrderCount() {
        try {
            Long count = redisTemplate.opsForZSet().zCard(PENDING_QUEUE_KEY);
            return count != null ? count : 0;
        } catch (Exception e) {
            log.warn("Failed to get pending order count: {}", e.getMessage());
            return 0;
        }
    }
}
