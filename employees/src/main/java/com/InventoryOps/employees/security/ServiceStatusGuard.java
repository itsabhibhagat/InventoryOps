package com.InventoryOps.employees.security;

import com.InventoryOps.employees.client.AuthServiceClient;
import com.InventoryOps.employees.client.ServiceConfigResponse;
import com.InventoryOps.employees.exception.ServiceDisabledException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "Is EMPLOYEE enabled for org X" gate (Section 5/6/18), checked on every request independently of
 * whether the ServiceEnabled/ServiceDisabled Kafka event has arrived — authorization never trusts
 * events alone (Section 6 step 4).
 *
 * <p>Resolution: fresh local cache -> Auth {@code /internal} source of truth -> bounded fail-open on
 * a cached value within the grace window -> otherwise fail CLOSED. Section 6 step 6 also applies to Payroll's own
 * scheduled runs: a batch job re-checks status between chunks and suspends cleanly rather than
 * half-processing a payroll.
 */
@Component
@Slf4j
public class ServiceStatusGuard {

    private final AuthServiceClient authServiceClient;
    private final long ttlSeconds;
    private final long failOpenGraceSeconds;
    private final boolean devAssumeEnabled;
    private final ConcurrentHashMap<UUID, CacheEntry> cache = new ConcurrentHashMap<>();

    public ServiceStatusGuard(AuthServiceClient authServiceClient,
                              @Value("${app.auth-service.service-config-cache-ttl-seconds:30}") long ttlSeconds,
                              @Value("${app.auth-service.fail-open-grace-seconds:300}") long failOpenGraceSeconds,
                              @Value("${app.auth-service.dev-assume-enabled:false}") boolean devAssumeEnabled) {
        this.authServiceClient = authServiceClient;
        this.ttlSeconds = ttlSeconds;
        this.failOpenGraceSeconds = failOpenGraceSeconds;
        this.devAssumeEnabled = devAssumeEnabled;
        if (devAssumeEnabled) {
            log.warn("app.auth-service.dev-assume-enabled=true — EMPLOYEE will be treated as ENABLED "
                    + "whenever Auth Service is unreachable. Never set this outside local development.");
        }
    }

    public void ensureEnabled(UUID organizationId, String serviceName) {
        String status = resolve(organizationId, serviceName).get(serviceName);
        if (!"ENABLED".equalsIgnoreCase(status)) {
            throw new ServiceDisabledException(serviceName);
        }
    }

    private Map<String, String> resolve(UUID organizationId, String serviceName) {
        CacheEntry cached = cache.get(organizationId);
        Instant now = Instant.now();

        if (cached != null && cached.fetchedAt.plusSeconds(ttlSeconds).isAfter(now)) {
            return cached.services;
        }
        try {
            ServiceConfigResponse response = authServiceClient.getServiceConfig(organizationId);
            CacheEntry entry = new CacheEntry(response.services(), now);
            cache.put(organizationId, entry);
            return entry.services;
        } catch (Exception e) {
            if (cached != null && cached.fetchedAt.plusSeconds(failOpenGraceSeconds).isAfter(now)) {
                log.warn("Auth unreachable for org {}; using cached service-config from {} (grace {}s): {}",
                        organizationId, cached.fetchedAt, failOpenGraceSeconds, e.getMessage());
                return cached.services;
            }
            if (devAssumeEnabled) {
                return Map.of(serviceName, "ENABLED");
            }
            log.error("Auth unreachable for org {} with no usable cache — failing CLOSED on {}: {}",
                    organizationId, serviceName, e.getMessage());
            throw new ServiceDisabledException(serviceName);
        }
    }

    private record CacheEntry(Map<String, String> services, Instant fetchedAt) {
    }
}
