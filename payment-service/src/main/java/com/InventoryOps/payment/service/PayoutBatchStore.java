package com.InventoryOps.payment.service;

import com.InventoryOps.payment.entity.PayoutBatch;
import com.InventoryOps.payment.enums.PayoutBatchStatus;
import com.InventoryOps.payment.repository.PayoutBatchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class PayoutBatchStore {

    private final PayoutBatchRepository repository;

    @Transactional(readOnly = true)
    public Optional<PayoutBatch> findBySource(UUID orgId, String sourceReferenceId) {
        return repository.findByOrganizationIdAndSourceReferenceId(orgId, sourceReferenceId);
    }

    @Transactional(readOnly = true)
    public Optional<PayoutBatch> findByBatchId(UUID orgId, String batchId) {
        return repository.findByOrganizationIdAndBatchId(orgId, batchId);
    }

    /**
     * Creates the batch, or returns the existing one for the same source reference. The unique index
     * on (organization_id, source_reference_id) is what makes a double-clicked "process payroll"
     * return the original run instead of paying every employee a second time.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PayoutBatch createOrGet(UUID orgId, String batchId, String sourceReferenceId,
                                   int totalItems, BigDecimal totalAmount, String currency, UUID createdBy) {
        Optional<PayoutBatch> existing = repository.findByOrganizationIdAndSourceReferenceId(orgId, sourceReferenceId);
        if (existing.isPresent()) {
            return existing.get();
        }
        try {
            return repository.saveAndFlush(PayoutBatch.builder()
                    .batchId(batchId)
                    .organizationId(orgId)
                    .sourceReferenceId(sourceReferenceId)
                    .status(PayoutBatchStatus.PROCESSING)
                    .totalItems(totalItems)
                    .totalAmount(totalAmount)
                    .currency(currency)
                    .createdBy(createdBy)
                    .build());
        } catch (DataIntegrityViolationException e) {
            return repository.findByOrganizationIdAndSourceReferenceId(orgId, sourceReferenceId)
                    .orElseThrow(() -> e);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PayoutBatch finalise(Long batchDbId, int succeeded, int failed) {
        PayoutBatch batch = repository.findById(batchDbId).orElseThrow();
        batch.setSucceededItems(succeeded);
        batch.setFailedItems(failed);
        batch.setCompletedAt(LocalDateTime.now());
        if (failed == 0) {
            batch.setStatus(PayoutBatchStatus.COMPLETED);
        } else if (succeeded == 0) {
            batch.setStatus(PayoutBatchStatus.FAILED);
        } else {
            batch.setStatus(PayoutBatchStatus.PARTIALLY_COMPLETED);
        }
        return repository.save(batch);
    }
}
