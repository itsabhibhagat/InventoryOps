package com.InventoryOps.payment.repository;

import com.InventoryOps.payment.entity.PayoutBatch;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface PayoutBatchRepository extends JpaRepository<PayoutBatch, Long> {
    Optional<PayoutBatch> findByOrganizationIdAndBatchId(UUID organizationId, String batchId);
    Optional<PayoutBatch> findByOrganizationIdAndSourceReferenceId(UUID organizationId, String sourceReferenceId);
    Page<PayoutBatch> findByOrganizationIdOrderByCreatedAtDesc(UUID organizationId, Pageable pageable);
}
