package com.dispatch.engine.controller;

import com.dispatch.engine.model.dto.SimulationConfig;
import com.dispatch.engine.model.dto.SimulationReport;
import com.dispatch.engine.simulation.LoadSimulator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/simulation")
@RequiredArgsConstructor
public class SimulationController {

    private final LoadSimulator loadSimulator;

    @PostMapping("/start")
    public ResponseEntity<Map<String, Object>> startSimulation(@RequestBody SimulationConfig config) {
        log.info("Starting simulation with config: {} drivers, {} orders, {} ops/sec",
                config.numberOfDrivers(), config.numberOfOrders(), config.ordersPerSecond());

        if (loadSimulator.isRunning()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Simulation is already running"));
        }

        loadSimulator.startSimulation(config);
        return ResponseEntity.accepted().body(Map.of(
                "status", "started",
                "config", config
        ));
    }

    @PostMapping("/stop")
    public ResponseEntity<Map<String, String>> stopSimulation() {
        log.info("Stopping simulation");

        if (!loadSimulator.isRunning()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "No simulation is currently running"));
        }

        loadSimulator.stopSimulation();
        return ResponseEntity.ok(Map.of("status", "stopped"));
    }

    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> getStatus() {
        return ResponseEntity.ok(Map.of(
                "running", loadSimulator.isRunning()
        ));
    }

    @GetMapping("/report")
    public ResponseEntity<SimulationReport> getReport() {
        SimulationReport report = loadSimulator.getReport();
        if (report == null) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(report);
    }
}
