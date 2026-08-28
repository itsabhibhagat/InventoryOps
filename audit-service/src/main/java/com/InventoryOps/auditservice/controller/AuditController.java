package com.InventoryOps.auditservice.controller;

import com.InventoryOps.auditservice.dto.AuditDtos.AuditEventResponse;
import com.InventoryOps.auditservice.entity.AuditEvent;
import com.InventoryOps.auditservice.repository.AuditEventRepository;
import com.InventoryOps.auditservice.repository.AuditEventSpecifications;
import com.InventoryOps.auditservice.security.RequirePermission;
import com.InventoryOps.auditservice.tenant.TenantContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

/**
 * The one query surface this service exposes (Section 15: "exposes a query API... for authorized
 * viewing"). Always org-scoped from {@link TenantContext}, never from a query param — filters here
 * narrow within that org, they don't widen past it.
 */
@RestController
@RequestMapping("/api/v1/audit")
@RequiredArgsConstructor
@Tag(name = "Audit", description = "Immutable business audit trail — query only, nothing here is ever written by a user request")
public class AuditController {

    private final AuditEventRepository repository;
    private final ObjectMapper objectMapper;

    @Value("${app.pagination.max-page-size:200}")
    private int maxPageSize;

    @GetMapping("/events")
    @RequirePermission("audit.view")
    @Operation(summary = "List audit events for the caller's organization",
            description = "Filterable by action, resourceType, resourceId, userId, and an occurred-at date range.")
    public Page<AuditEventResponse> getEvents(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String resourceType,
            @RequestParam(required = false) String resourceId,
            @RequestParam(required = false) UUID userId,
            @Parameter(description = "ISO-8601 instant, inclusive lower bound") @RequestParam(required = false) Instant occurredFrom,
            @Parameter(description = "ISO-8601 instant, inclusive upper bound") @RequestParam(required = false) Instant occurredTo,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        Specification<AuditEvent> spec = AuditEventSpecifications.forOrganization(TenantContext.getOrganizationId())
                .and(AuditEventSpecifications.withFilters(action, resourceType, resourceId, userId, occurredFrom, occurredTo));

        int boundedSize = Math.min(Math.max(size, 1), maxPageSize);
        Page<AuditEvent> rows = repository.findAll(spec,
                PageRequest.of(Math.max(page, 0), boundedSize, Sort.by(Sort.Direction.DESC, "occurredAt")));

        return rows.map(this::toResponse);
    }

    private AuditEventResponse toResponse(AuditEvent row) {
        return new AuditEventResponse(
                row.getId(), row.getEventId(), row.getOrganizationId(), row.getUserId(),
                row.getAction(), row.getResourceType(), row.getResourceId(), row.getOccurredAt(),
                row.getIpAddress(), row.getRequestId(), row.getCorrelationId(), row.getProducer(),
                parseJson(row.getBeforeState()), parseJson(row.getAfterState()), row.getResult());
    }

    private JsonNode parseJson(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return objectMapper.readTree(raw);
        } catch (Exception e) {
            return null;
        }
    }
}
