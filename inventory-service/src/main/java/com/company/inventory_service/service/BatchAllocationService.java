package com.company.inventory_service.service;

import com.company.inventory_service.domain.Batch;
import com.company.inventory_service.domain.Product;
import com.company.inventory_service.exception.Exceptions;
import com.company.inventory_service.repository.BatchRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * FEFO (first-expiry-first-out) consumption planning for batch-tracked products, shared by
 * stock-out and wastage — both remove stock and both must draw down {@link Batch#getRemainingQty()}
 * so it stays consistent with the aggregate {@code Stock} balance (previously it only ever
 * increased on receipt and was never decremented on consumption).
 *
 * <p>Note: {@code Batch} is tracked per-product, not per-(product, location) — the schema doesn't
 * scope batches by location yet, so this allocates against the product's batches globally. Correct
 * for a single-location deployment; a Phase 2 item if multi-location batch residency needs to be
 * modeled precisely (see INVENTORY_SERVICE_GUIDE.md).
 */
@Component
public class BatchAllocationService {

    private final BatchRepository batchRepository;

    public BatchAllocationService(BatchRepository batchRepository) {
        this.batchRepository = batchRepository;
    }

    public record Allocation(UUID batchId, BigDecimal qty) {
    }

    /**
     * Returns the batches (and how much of each) to consume for {@code qty} units of
     * {@code product}, decrementing each batch's remaining quantity as it allocates. For a
     * non-batch-tracked product, returns a single allocation with a null batch id. Must run inside
     * the caller's existing transaction (no @Transactional here — this never runs standalone).
     */
    public List<Allocation> allocate(UUID organizationId, Product product, BigDecimal qty) {
        if (!product.isBatchTracked()) {
            return List.of(new Allocation(null, qty));
        }

        List<Batch> candidates = batchRepository.findConsumableFefo(organizationId, product.getId());
        List<Allocation> plan = new ArrayList<>();
        BigDecimal remaining = qty;

        for (Batch batch : candidates) {
            if (remaining.signum() <= 0) {
                break;
            }
            BigDecimal take = remaining.compareTo(batch.getRemainingQty()) <= 0 ? remaining : batch.getRemainingQty();
            if (take.signum() <= 0) {
                continue;
            }
            batch.setRemainingQty(batch.getRemainingQty().subtract(take));
            batchRepository.save(batch);
            plan.add(new Allocation(batch.getId(), take));
            remaining = remaining.subtract(take);
        }

        if (remaining.signum() > 0) {
            // Stock said enough was on hand, but per-batch bookkeeping doesn't cover it — a data
            // inconsistency (e.g. batches created before this fix shipped). Fail loudly rather than
            // silently under-allocate.
            throw Exceptions.conflict("BATCH_QUANTITY_INCONSISTENT",
                    "Product " + product.getId() + " is batch-tracked but its batches only cover "
                            + qty.subtract(remaining) + " of the requested " + qty
                            + " units — batch records need reconciliation");
        }

        return plan;
    }
}
