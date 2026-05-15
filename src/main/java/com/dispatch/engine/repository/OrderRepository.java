package com.dispatch.engine.repository;

import com.dispatch.engine.model.entity.Order;
import com.dispatch.engine.model.enums.OrderStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface OrderRepository extends JpaRepository<Order, UUID> {

    List<Order> findByStatusOrderByPriorityDescCreatedAtAsc(OrderStatus status);

    List<Order> findByStatusIn(List<OrderStatus> statuses);

    @Query("SELECT o FROM Order o WHERE o.status = :status ORDER BY o.priority DESC, o.createdAt ASC")
    List<Order> findPendingOrdersByPriority(@Param("status") OrderStatus status, Pageable pageable);

    long countByStatus(OrderStatus status);

    long countByStatusIn(List<OrderStatus> statuses);

    @Modifying
    @Query(value = """
            UPDATE orders
            SET pickup_location = ST_SetSRID(ST_MakePoint(:pickupLng, :pickupLat), 4326)::geography,
                dropoff_location = ST_SetSRID(ST_MakePoint(:dropoffLng, :dropoffLat), 4326)::geography,
                updated_at = NOW()
            WHERE id = :orderId
            """, nativeQuery = true)
    void updateLocations(@Param("orderId") UUID orderId,
                         @Param("pickupLat") double pickupLat,
                         @Param("pickupLng") double pickupLng,
                         @Param("dropoffLat") double dropoffLat,
                         @Param("dropoffLng") double dropoffLng);
}
