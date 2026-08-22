package com.company.inventory_service.web;

import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.LivenessState;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Plain liveness/readiness aliases (architecture doc Section 23) on top of Spring Boot's
 * availability state, which {@code management.endpoint.health.probes.enabled=true} already tracks
 * via /actuator/health/liveness and /readiness. These are thin, unauthenticated (see TenantFilter's
 * public-path allow-list) convenience aliases for orchestrators that expect the plain paths.
 */
@RestController
public class HealthAliasController {

    private final ApplicationAvailability availability;

    public HealthAliasController(ApplicationAvailability availability) {
        this.availability = availability;
    }

    @GetMapping("/healthz")
    public ResponseEntity<Map<String, String>> healthz() {
        boolean live = availability.getLivenessState() == LivenessState.CORRECT;
        return ResponseEntity.status(live ? 200 : 503).body(Map.of("status", live ? "UP" : "DOWN"));
    }

    @GetMapping("/readyz")
    public ResponseEntity<Map<String, String>> readyz() {
        boolean ready = availability.getReadinessState() == ReadinessState.ACCEPTING_TRAFFIC;
        return ResponseEntity.status(ready ? 200 : 503).body(Map.of("status", ready ? "UP" : "DOWN"));
    }
}
