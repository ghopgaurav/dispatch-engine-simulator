package com.dispatch.engine.controller;

import com.dispatch.engine.model.dto.DispatchMetrics;
import com.dispatch.engine.model.dto.DispatchRequest;
import com.dispatch.engine.model.dto.DispatchResponse;
import com.dispatch.engine.service.dispatch.DispatchEngine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/dispatch")
@RequiredArgsConstructor
public class DispatchController {

    private final DispatchEngine dispatchEngine;

    @PostMapping
    public ResponseEntity<DispatchResponse> dispatch(@RequestBody DispatchRequest request) {
        log.info("Dispatching order: {}", request.orderId());
        DispatchResponse response = dispatchEngine.dispatchOrder(request.orderId());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/batch")
    public ResponseEntity<Map<String, Object>> triggerBatchProcessing() {
        log.info("Triggering batch dispatch processing");
        dispatchEngine.processPendingOrders();
        return ResponseEntity.ok(Map.of("status", "completed"));
    }

    @GetMapping("/metrics")
    public ResponseEntity<DispatchMetrics> getMetrics() {
        return ResponseEntity.ok(dispatchEngine.getMetrics());
    }
}
