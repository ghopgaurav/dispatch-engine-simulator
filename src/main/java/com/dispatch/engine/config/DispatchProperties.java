package com.dispatch.engine.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "dispatch")
public class DispatchProperties {

    private double searchRadiusKm = 5.0;
    private int maxRetryAttempts = 3;
    private long retryDelayMs = 500;
    private int assignmentTimeoutSeconds = 30;
    private int batchSize = 50;
    private Topics topics = new Topics();

    @Getter
    @Setter
    public static class Topics {
        private String dispatchEvents = "dispatch-events";
        private String driverUpdates = "driver-updates";
        private String orderUpdates = "order-updates";
        private String dispatchMetrics = "dispatch-metrics";
    }
}
