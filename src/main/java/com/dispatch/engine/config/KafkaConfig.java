package com.dispatch.engine.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class KafkaConfig {

    private final DispatchProperties dispatchProperties;

    public KafkaConfig(DispatchProperties dispatchProperties) {
        this.dispatchProperties = dispatchProperties;
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, Object> kafkaListenerContainerFactory(
            ConsumerFactory<String, Object> consumerFactory) {
        ConcurrentKafkaListenerContainerFactory<String, Object> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory);
        factory.setConcurrency(3);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        factory.setCommonErrorHandler(new DefaultErrorHandler(
                new FixedBackOff(dispatchProperties.getRetryDelayMs(), dispatchProperties.getMaxRetryAttempts())));
        return factory;
    }

    @Bean
    public KafkaTemplate<String, Object> kafkaTemplate(ProducerFactory<String, Object> producerFactory) {
        return new KafkaTemplate<>(producerFactory);
    }

    @Bean
    public NewTopic dispatchEventsTopic() {
        return TopicBuilder.name(dispatchProperties.getTopics().getDispatchEvents())
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic driverUpdatesTopic() {
        return TopicBuilder.name(dispatchProperties.getTopics().getDriverUpdates())
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic orderUpdatesTopic() {
        return TopicBuilder.name(dispatchProperties.getTopics().getOrderUpdates())
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic dispatchMetricsTopic() {
        return TopicBuilder.name(dispatchProperties.getTopics().getDispatchMetrics())
                .partitions(3)
                .replicas(1)
                .build();
    }
}
