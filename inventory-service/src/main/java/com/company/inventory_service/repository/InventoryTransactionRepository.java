package com.company.inventory_service.repository;

import com.company.inventory_service.domain.InventoryTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface InventoryTransactionRepository extends JpaRepository<InventoryTransaction, UUID> {

    Page<InventoryTransaction> findAllByOrganizationIdAndProductIdAndLocationIdOrderByCreatedAtDesc(
            UUID organizationId, UUID productId, UUID locationId, Pageable pageable);

    Page<InventoryTransaction> findAllByOrganizationIdOrderByCreatedAtDesc(UUID organizationId, Pageable pageable);

    List<InventoryTransaction> findAllByOrganizationIdAndActivityId(UUID organizationId, UUID activityId);

    boolean existsByOrganizationIdAndIdempotencyKey(UUID organizationId, String idempotencyKey);
}
