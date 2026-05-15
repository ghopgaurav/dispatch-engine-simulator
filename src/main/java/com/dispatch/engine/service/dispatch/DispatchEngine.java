package com.dispatch.engine.service.dispatch;

import com.dispatch.engine.model.dto.DispatchMetrics;
import com.dispatch.engine.model.dto.DispatchResponse;

import java.util.UUID;

public interface DispatchEngine {

    DispatchResponse dispatchOrder(UUID orderId);

    void processPendingOrders();

    void handleAssignmentTimeout();

    void retryFailedDispatch(UUID orderId);

    DispatchMetrics getMetrics();
}
