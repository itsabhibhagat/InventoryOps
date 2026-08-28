package com.InventoryOps.authservice.service;

import com.InventoryOps.authservice.dto.AuthDtos.ServicesResponse;
import com.InventoryOps.authservice.dto.ServiceConfigResponse;
import com.InventoryOps.authservice.entity.OrganizationServiceConfig;
import com.InventoryOps.authservice.enums.ServiceStatus;
import com.InventoryOps.authservice.event.OutboxWriter;
import com.InventoryOps.authservice.exception.Exceptions;
import com.InventoryOps.authservice.repository.OrganizationServiceConfigRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Section 5/6: the actual enable/disable flow and the internal lookup other services call.
 * Enable/disable is always: DB update (source of truth) → outbox event, in that order and in the
 * SAME transaction — Section 6 step 4 is explicit that "authorization never trusts events alone",
 * so the DB write must be able to stand on its own even if Kafka never delivers the event.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OrgServiceConfigService {

    private final OrganizationServiceConfigRepository repository;
    private final OutboxWriter outboxWriter;

    @Transactional
    public void setStatus(UUID organizationId, String serviceName, ServiceStatus newStatus, UUID actorUserId) {
        if (!ServiceCatalog.isValid(serviceName)) {
            throw Exceptions.validation("Unknown service: " + serviceName);
        }

        OrganizationServiceConfig.Id id = new OrganizationServiceConfig.Id(organizationId, serviceName);
        OrganizationServiceConfig config = repository.findById(id).orElseGet(() -> {
            OrganizationServiceConfig created = new OrganizationServiceConfig(
                    organizationId, serviceName, ServiceStatus.ENABLED, Instant.now(), 0);
            return created;
        });

        ServiceStatus previousStatus = config.getStatus();
        config.setStatus(newStatus);
        config.setVersion(config.getVersion() + 1);
        config.setUpdatedBy(actorUserId);
        if (newStatus == ServiceStatus.ENABLED) {
            config.setEnabledAt(Instant.now());
        } else {
            config.setDisabledAt(Instant.now());
        }
        repository.save(config);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("service_name", serviceName);
        payload.put("actor_user_id", actorUserId);
        payload.put("previous_status", previousStatus == null ? null : previousStatus.name());
        payload.put("version", config.getVersion());
        String eventType = newStatus == ServiceStatus.ENABLED ? "ServiceEnabled" : "ServiceDisabled";
        outboxWriter.append("OrganizationServiceConfig", organizationId, eventType, organizationId, payload);

        // Explicit Audited envelope alongside the domain event above (Section 16's note: "each
        // service also emits an explicit Audited{action, before, after} envelope... when the change
        // is audit-sensitive (e.g., permission changes, service enable/disable)") — Audit Service
        // uses this directly rather than having to infer resource_type/before/after from the
        // ServiceEnabled/ServiceDisabled payload's generic shape.
        Map<String, Object> auditedPayload = new LinkedHashMap<>();
        auditedPayload.put("action", eventType);
        auditedPayload.put("resourceType", "OrganizationServiceConfig");
        auditedPayload.put("resourceId", serviceName);
        auditedPayload.put("actorUserId", actorUserId);
        auditedPayload.put("before", Map.of("status", previousStatus == null ? "NONE" : previousStatus.name()));
        auditedPayload.put("after", Map.of("status", newStatus.name()));
        outboxWriter.append("OrganizationServiceConfig", organizationId, "Audited", organizationId, auditedPayload);

        log.info("Organization {} service {} -> {} (actor {})", organizationId, serviceName, newStatus, actorUserId);
    }

    /** Internal, service-to-service source of truth (Section 5) — the raw INVENTORY/EMPLOYEE/... shape. */
    public ServiceConfigResponse getInternalConfig(UUID organizationId) {
        List<OrganizationServiceConfig> rows = repository.findById_OrganizationId(organizationId);
        Map<String, String> services = new LinkedHashMap<>();
        int maxVersion = 0;
        for (OrganizationServiceConfig row : rows) {
            services.put(row.getId().getServiceName(), row.getStatus().name());
            maxVersion = Math.max(maxVersion, row.getVersion());
        }
        return new ServiceConfigResponse(organizationId, services, maxVersion);
    }

    /** User-facing friendly shape (Section 7) — booleans, camelCase keys. */
    public ServicesResponse getFriendlyConfig(UUID organizationId) {
        List<OrganizationServiceConfig> rows = repository.findById_OrganizationId(organizationId);
        Map<String, ServiceStatus> byName = new LinkedHashMap<>();
        int maxVersion = 0;
        for (OrganizationServiceConfig row : rows) {
            byName.put(row.getId().getServiceName(), row.getStatus());
            maxVersion = Math.max(maxVersion, row.getVersion());
        }

        Map<String, Boolean> friendly = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : ServiceCatalog.INTERNAL_TO_FRIENDLY.entrySet()) {
            ServiceStatus status = byName.get(entry.getKey());
            friendly.put(entry.getValue(), status == ServiceStatus.ENABLED);
        }
        return new ServicesResponse(organizationId, friendly, maxVersion);
    }
}
