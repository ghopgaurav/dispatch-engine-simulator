package com.dispatch.engine.kafka;

import com.dispatch.engine.model.entity.DispatchEventEntity;
import com.dispatch.engine.model.event.DispatchEvent;
import com.dispatch.engine.repository.DispatchEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component
public class DispatchEventConsumer {

    private final DispatchEventRepository dispatchEventRepository;
    private final ObjectMapper objectMapper;

    public DispatchEventConsumer(DispatchEventRepository dispatchEventRepository,
                                 ObjectMapper objectMapper) {
        this.dispatchEventRepository = dispatchEventRepository;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${dispatch.topics.dispatch-events}", groupId = "dispatch-engine-events")
    public void consumeDispatchEvent(@Payload DispatchEvent event,
                                     @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
                                     @Header(KafkaHeaders.RECEIVED_KEY) String key) {
        try {
            log.debug("Consumed dispatch event: type={}, entityId={}, topic={}",
                    event.getEventType(), event.getEntityId(), topic);

            String payloadJson = serializePayload(event.getPayload());

            DispatchEventEntity entity = DispatchEventEntity.builder()
                    .eventType(event.getEventType())
                    .entityId(event.getEntityId())
                    .entityType(event.getEntityType())
                    .payload(payloadJson)
                    .build();

            dispatchEventRepository.save(entity);

            log.debug("Dispatch event persisted: type={}, entityId={}", event.getEventType(), event.getEntityId());
        } catch (Exception e) {
            log.error("Error processing dispatch event: type={}, entityId={}",
                    event != null ? event.getEventType() : "null",
                    event != null ? event.getEntityId() : "null", e);
        }
    }

    @KafkaListener(topics = "${dispatch.topics.dispatch-metrics}", groupId = "dispatch-engine-metrics")
    public void consumeMetrics(@Payload Map<String, Object> metricData,
                               @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        try {
            log.debug("Consumed metric: data={}, topic={}", metricData, topic);
        } catch (Exception e) {
            log.error("Error processing metric event", e);
        }
    }

    private String serializePayload(Map<String, Object> payload) {
        if (payload == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            log.warn("Failed to serialize event payload, storing as toString()", e);
            return payload.toString();
        }
    }
}
