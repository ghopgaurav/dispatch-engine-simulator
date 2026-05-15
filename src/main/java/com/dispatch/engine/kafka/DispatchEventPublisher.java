package com.dispatch.engine.kafka;

import com.dispatch.engine.config.DispatchProperties;
import com.dispatch.engine.model.enums.EventType;
import com.dispatch.engine.model.event.DispatchEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
public class DispatchEventPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final DispatchProperties dispatchProperties;

    public DispatchEventPublisher(KafkaTemplate<String, Object> kafkaTemplate,
                                  DispatchProperties dispatchProperties) {
        this.kafkaTemplate = kafkaTemplate;
        this.dispatchProperties = dispatchProperties;
    }

    public void publishEvent(DispatchEvent event) {
        String topic = resolveTopicForEvent(event.getEventType());
        String key = event.getEntityId().toString();

        log.debug("Publishing event: type={}, entityId={}, topic={}", event.getEventType(), event.getEntityId(), topic);

        kafkaTemplate.send(topic, key, event)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.error("Failed to publish event: type={}, entityId={}, topic={}",
                                event.getEventType(), event.getEntityId(), topic, ex);
                    } else {
                        log.debug("Event published successfully: type={}, entityId={}, partition={}, offset={}",
                                event.getEventType(), event.getEntityId(),
                                result.getRecordMetadata().partition(),
                                result.getRecordMetadata().offset());
                    }
                });
    }

    public void publishMetric(String metricName, Map<String, Object> data) {
        String topic = dispatchProperties.getTopics().getDispatchMetrics();
        String key = metricName;

        Map<String, Object> metricPayload = Map.of(
                "metricName", metricName,
                "data", data,
                "timestamp", Instant.now().toString()
        );

        log.debug("Publishing metric: name={}, topic={}", metricName, topic);

        kafkaTemplate.send(topic, key, metricPayload)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.error("Failed to publish metric: name={}", metricName, ex);
                    }
                });
    }

    private String resolveTopicForEvent(EventType eventType) {
        String name = eventType.name();
        if (name.startsWith("ORDER_")) {
            return dispatchProperties.getTopics().getOrderUpdates();
        } else if (name.startsWith("DRIVER_")) {
            return dispatchProperties.getTopics().getDriverUpdates();
        } else {
            return dispatchProperties.getTopics().getDispatchEvents();
        }
    }
}
