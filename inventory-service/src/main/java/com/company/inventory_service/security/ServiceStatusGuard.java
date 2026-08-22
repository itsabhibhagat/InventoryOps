package com.company.inventory_service.security;

import com.company.inventory_service.client.AuthServiceClient;
import com.company.inventory_service.client.ServiceConfigResponse;
import com.company.inventory_service.exception.Exceptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Local, short-TTL cache of "is service X enabled for org Y" (architecture doc Section 5/6/18).
 * Resolution order on every check:
 * <ol>
 *   <li>Fresh cache entry (within {@code service-config-cache-ttl-seconds}) — use it.</li>
 *   <li>Cache miss/expired — call Auth's {@code /internal} source-of-truth endpoint.</li>
 *   <li>Auth unreachable, but a cached entry exists and is younger than
 *       {@code fail-open-grace-seconds} — use it anyway, with a warning (bounded fail-open: covers
 *       a real Auth blip without silently trusting arbitrarily old data).</li>
 *   <li>Auth unreachable and there's no cache, or the cache is older than the grace window — DENY
 *       (fail-closed). An unknown-availability service is treated as disabled, not enabled: the
 *       opposite failure mode (indefinite fail-open) would mean an Auth outage silently defeats
 *       every org's "disable this service" control.</li>
 * </ol>
 * This check is independent of whether the ServiceDisabled/ServiceEnabled Kafka event has arrived —
 * authorization never trusts events alone (Section 6 step 4).
 */
@Component
public class ServiceStatusGuard {

    private static final Logger log = LoggerFactory.getLogger(ServiceStatusGuard.class);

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
            log.warn("app.auth-service.dev-assume-enabled=true — this build will treat every "
                    + "service as ENABLED whenever Auth Service is unreachable, with NO grace-period "
                    + "limit. This must never be set in an environment where Auth Service is real "
                    + "(see the 'local' Spring profile / README-INVENTORY.md).");
        }
    }

    public void ensureEnabled(UUID organizationId, String serviceName) {
        Map<String, String> services = resolve(organizationId, serviceName);
        String status = services.get(serviceName);
        if (!"ENABLED".equalsIgnoreCase(status)) {
            throw Exceptions.serviceDisabled(serviceName);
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
                log.warn("Auth service unreachable for org {}; using cached service-config from {} "
                                + "(within {}s grace window) — bounded fail-open for {}: {}",
                        organizationId, cached.fetchedAt, failOpenGraceSeconds, serviceName, e.getMessage());
                return cached.services;
            }
            if (devAssumeEnabled) {
                return Map.of(serviceName, "ENABLED");
            }
            log.error("Auth service unreachable for org {} and no usable cached service-config "
                            + "(cache {}) — failing CLOSED, denying access to {}: {}",
                    organizationId, cached == null ? "absent" : "stale beyond grace window", serviceName, e.getMessage());
            throw Exceptions.serviceDisabled(serviceName);
        }
    }

    private record CacheEntry(Map<String, String> services, Instant fetchedAt) {
    }
}
