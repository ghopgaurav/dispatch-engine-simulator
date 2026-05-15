package com.dispatch.engine.repository;

import com.dispatch.engine.model.entity.DispatchAssignment;
import com.dispatch.engine.model.enums.AssignmentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface DispatchAssignmentRepository extends JpaRepository<DispatchAssignment, UUID> {

    List<DispatchAssignment> findByOrderIdOrderByAttemptNumberDesc(UUID orderId);

    Optional<DispatchAssignment> findByOrderIdAndStatus(UUID orderId, AssignmentStatus status);

    List<DispatchAssignment> findByDriverIdAndStatus(UUID driverId, AssignmentStatus status);

    @Query("SELECT da FROM DispatchAssignment da WHERE da.status = :status AND da.offeredAt < :cutoff")
    List<DispatchAssignment> findExpiredAssignments(@Param("status") AssignmentStatus status,
                                                     @Param("cutoff") Instant cutoff);

    long countByStatus(AssignmentStatus status);
}
