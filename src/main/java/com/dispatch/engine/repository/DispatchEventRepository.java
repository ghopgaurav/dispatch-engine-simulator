package com.dispatch.engine.repository;

import com.dispatch.engine.model.entity.DispatchEventEntity;
import com.dispatch.engine.model.enums.EventType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public interface DispatchEventRepository extends JpaRepository<DispatchEventEntity, Long> {

    List<DispatchEventEntity> findByEntityId(UUID entityId);

    List<DispatchEventEntity> findByEventType(EventType eventType);

    List<DispatchEventEntity> findByCreatedAtAfter(Instant since);
}
