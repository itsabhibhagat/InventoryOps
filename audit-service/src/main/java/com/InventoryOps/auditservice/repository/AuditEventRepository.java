package com.InventoryOps.auditservice.repository;

import com.InventoryOps.auditservice.entity.AuditEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.UUID;

/**
 * Read (query API) + insert (Kafka ingestion) only — no update/delete method is declared anywhere
 * on this interface, on purpose (Section 15: audit rows are immutable once written).
 * {@link JpaSpecificationExecutor} backs the query API's optional filters (Section 33:
 * "filterable, paginated").
 */
public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID>, JpaSpecificationExecutor<AuditEvent> {

    boolean existsByEventId(UUID eventId);

    Page<AuditEvent> findByOrganizationId(UUID organizationId, Pageable pageable);
}
