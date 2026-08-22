package com.company.inventory_service.repository;

import com.company.inventory_service.domain.OutboxEvent;
import com.company.inventory_service.domain.enums.OutboxStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Deliberately NOT organization-scoped in its query methods: the relay poller (background thread,
 * no per-request tenant context) must scan pending events across all organizations. See the note in
 * V1__init_inventory_schema.sql on why this table is excluded from RLS.
 */
public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {
    List<OutboxEvent> findAllByStatusOrderByCreatedAtAsc(OutboxStatus status, Pageable pageable);
}
