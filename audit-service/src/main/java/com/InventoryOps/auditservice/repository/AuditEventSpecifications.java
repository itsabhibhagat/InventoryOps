package com.InventoryOps.auditservice.repository;

import com.InventoryOps.auditservice.entity.AuditEvent;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.UUID;

/**
 * Builds the {@code GET /api/v1/audit/events} filter set (Section 33: "filterable, paginated").
 * organizationId is always applied — never optional, that's the tenant boundary (Section 4).
 */
public final class AuditEventSpecifications {
    private AuditEventSpecifications() {
    }

    public static Specification<AuditEvent> forOrganization(UUID organizationId) {
        return (root, query, cb) -> cb.equal(root.get("organizationId"), organizationId);
    }

    public static Specification<AuditEvent> withFilters(String action, String resourceType, String resourceId,
                                                          UUID userId, Instant from, Instant to) {
        return (root, query, cb) -> {
            var predicate = cb.conjunction();
            if (action != null && !action.isBlank()) {
                predicate = cb.and(predicate, cb.equal(root.get("action"), action));
            }
            if (resourceType != null && !resourceType.isBlank()) {
                predicate = cb.and(predicate, cb.equal(root.get("resourceType"), resourceType));
            }
            if (resourceId != null && !resourceId.isBlank()) {
                predicate = cb.and(predicate, cb.equal(root.get("resourceId"), resourceId));
            }
            if (userId != null) {
                predicate = cb.and(predicate, cb.equal(root.get("userId"), userId));
            }
            if (from != null) {
                predicate = cb.and(predicate, cb.greaterThanOrEqualTo(root.get("occurredAt"), from));
            }
            if (to != null) {
                predicate = cb.and(predicate, cb.lessThanOrEqualTo(root.get("occurredAt"), to));
            }
            return predicate;
        };
    }
}
