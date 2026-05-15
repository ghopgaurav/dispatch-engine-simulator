package com.dispatch.engine.model.event;

import com.dispatch.engine.model.enums.EventType;
import lombok.*;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DispatchEvent {

    private EventType eventType;
    private UUID entityId;
    private String entityType;
    private Map<String, Object> payload;

    @Builder.Default
    private Instant timestamp = Instant.now();

    public static DispatchEvent of(EventType eventType, UUID entityId, String entityType, Map<String, Object> payload) {
        return DispatchEvent.builder()
                .eventType(eventType)
                .entityId(entityId)
                .entityType(entityType)
                .payload(payload)
                .build();
    }
}
