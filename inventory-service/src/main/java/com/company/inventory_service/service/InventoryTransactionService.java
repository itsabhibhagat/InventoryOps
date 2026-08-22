package com.company.inventory_service.service;

import com.company.inventory_service.domain.Batch;
import com.company.inventory_service.domain.InventoryTransaction;
import com.company.inventory_service.domain.Product;
import com.company.inventory_service.domain.Stock;
import com.company.inventory_service.domain.enums.TransactionType;
import com.company.inventory_service.dto.InventoryTransactionDtos.AdjustmentRequest;
import com.company.inventory_service.dto.InventoryTransactionDtos.StockInRequest;
import com.company.inventory_service.dto.InventoryTransactionDtos.StockOutRequest;
import com.company.inventory_service.dto.InventoryTransactionDtos.TransferRequest;
import com.company.inventory_service.event.OutboxWriter;
import com.company.inventory_service.exception.Exceptions;
import com.company.inventory_service.repository.BatchRepository;
import com.company.inventory_service.repository.InventoryTransactionRepository;
import com.company.inventory_service.repository.ProductRepository;
import com.company.inventory_service.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Core stock-movement logic (architecture doc Section 11 & 40 flows D–G). Every mutating method
 * here: (1) checks the caller's location scope, (2) locks the affected Stock row(s), (3) appends an
 * immutable InventoryTransaction with before/after quantities, (4) writes the accompanying outbox
 * event in the same transaction. Permission + service-enabled checks happen one layer up, in the
 * controller, via {@link com.company.inventory_service.security.RequirePermission}.
 */
@Service
public class InventoryTransactionService {

    private final ProductRepository productRepository;
    private final InventoryTransactionRepository transactionRepository;
    private final BatchRepository batchRepository;
    private final StockService stockService;
    private final OutboxWriter outboxWriter;
    private final CostingService costingService;
    private final BatchAllocationService batchAllocationService;
    private final BigDecimal largeAdjustmentThreshold;

    public InventoryTransactionService(ProductRepository productRepository,
                                        InventoryTransactionRepository transactionRepository,
                                        BatchRepository batchRepository,
                                        StockService stockService,
                                        OutboxWriter outboxWriter,
                                        CostingService costingService,
                                        BatchAllocationService batchAllocationService,
                                        @Value("${app.inventory.large-adjustment-threshold:100}") BigDecimal largeAdjustmentThreshold) {
        this.productRepository = productRepository;
        this.transactionRepository = transactionRepository;
        this.batchRepository = batchRepository;
        this.stockService = stockService;
        this.outboxWriter = outboxWriter;
        this.costingService = costingService;
        this.batchAllocationService = batchAllocationService;
        this.largeAdjustmentThreshold = largeAdjustmentThreshold;
    }

    @Transactional
    public InventoryTransaction stockIn(StockInRequest request) {
        UUID organizationId = TenantContext.getOrganizationId();
        requireLocationScope(request.locationId());
        Product product = requireProduct(organizationId, request.productId());

        Stock stock = stockService.lockOrCreate(organizationId, request.productId(), request.locationId());
        BigDecimal before = stock.getQuantityOnHand();
        BigDecimal after = before.add(request.qty());
        stock.setQuantityOnHand(after);

        costingService.applyReceipt(product, before, request.qty(), request.unitCost());

        UUID batchId = null;
        if (product.isBatchTracked() && request.batchNo() != null && !request.batchNo().isBlank()) {
            batchId = upsertBatch(organizationId, product.getId(), request.batchNo(), request.expiryDate(), request.qty());
        }

        InventoryTransaction txn = newTxn(organizationId, request.productId(), request.locationId(),
                TransactionType.STOCK_IN, request.qty(), request.unitCost(), before, after);
        txn.setBatchId(batchId);
        txn.setReferenceType(request.referenceType());
        txn.setReferenceId(request.referenceId());
        transactionRepository.save(txn);

        outboxWriter.append("InventoryTransaction", txn.getId(), "InventoryStockReceived", payload(
                "product_id", request.productId(), "location_id", request.locationId(),
                "qty", request.qty(), "unit_cost", request.unitCost()));

        return txn;
    }

    /**
     * Returns one InventoryTransaction row per batch actually consumed (FEFO — see
     * {@link BatchAllocationService}), so the ledger stays accurate at the batch level. For a
     * non-batch-tracked product this is always a single-element list, same as before.
     */
    @Transactional
    public List<InventoryTransaction> stockOut(StockOutRequest request) {
        UUID organizationId = TenantContext.getOrganizationId();
        requireLocationScope(request.locationId());
        Product product = requireProduct(organizationId, request.productId());

        Stock stock = stockService.lockOrCreate(organizationId, request.productId(), request.locationId());
        BigDecimal before = stock.getQuantityOnHand();
        if (before.compareTo(request.qty()) < 0) {
            throw Exceptions.insufficientStock(request.productId().toString(), request.locationId().toString());
        }

        List<BatchAllocationService.Allocation> allocations =
                batchAllocationService.allocate(organizationId, product, request.qty());

        List<InventoryTransaction> rows = new ArrayList<>();
        BigDecimal running = before;
        for (BatchAllocationService.Allocation allocation : allocations) {
            BigDecimal rowBefore = running;
            BigDecimal rowAfter = running.subtract(allocation.qty());
            InventoryTransaction txn = newTxn(organizationId, request.productId(), request.locationId(),
                    TransactionType.STOCK_OUT, allocation.qty(), product.getCostAvg(), rowBefore, rowAfter);
            txn.setBatchId(allocation.batchId());
            txn.setActivityId(request.activityId());
            txn.setEmployeeId(request.employeeId());
            txn.setReferenceType(request.referenceType());
            txn.setReferenceId(request.referenceId());
            transactionRepository.save(txn);
            rows.add(txn);
            running = rowAfter;
        }
        stock.setQuantityOnHand(running);

        outboxWriter.append("InventoryTransaction", rows.get(0).getId(), "InventoryStockIssued", payload(
                "product_id", request.productId(), "location_id", request.locationId(), "qty", request.qty(),
                "batch_count", rows.size()));

        return rows;
    }

    @Transactional
    public InventoryTransaction transfer(TransferRequest request) {
        UUID organizationId = TenantContext.getOrganizationId();
        requireLocationScope(request.fromLocationId());
        Product product = requireProduct(organizationId, request.productId());

        // Always lock the two (product, location) rows in a fixed, canonical order (by location id),
        // regardless of transfer direction. Without this, two concurrent transfers of the same
        // product in OPPOSITE directions between the same two locations lock source-then-dest in
        // opposite order and deadlock in Postgres. Locking by a total order that's independent of
        // "which one is source" makes that impossible.
        boolean fromFirst = request.fromLocationId().compareTo(request.toLocationId()) <= 0;
        UUID firstLocationId = fromFirst ? request.fromLocationId() : request.toLocationId();
        UUID secondLocationId = fromFirst ? request.toLocationId() : request.fromLocationId();
        Stock firstLock = stockService.lockOrCreate(organizationId, request.productId(), firstLocationId);
        Stock secondLock = stockService.lockOrCreate(organizationId, request.productId(), secondLocationId);
        Stock source = fromFirst ? firstLock : secondLock;
        Stock dest = fromFirst ? secondLock : firstLock;

        if (source.getQuantityOnHand().compareTo(request.qty()) < 0) {
            throw Exceptions.insufficientStock(request.productId().toString(), request.fromLocationId().toString());
        }
        BigDecimal sourceBefore = source.getQuantityOnHand();
        BigDecimal sourceAfter = sourceBefore.subtract(request.qty());
        source.setQuantityOnHand(sourceAfter);

        BigDecimal destBefore = dest.getQuantityOnHand();
        BigDecimal destAfter = destBefore.add(request.qty());
        dest.setQuantityOnHand(destAfter);

        UUID transferGroupId = UUID.randomUUID();

        InventoryTransaction outTxn = newTxn(organizationId, request.productId(), request.fromLocationId(),
                TransactionType.TRANSFER, request.qty(), product.getCostAvg(), sourceBefore, sourceAfter);
        outTxn.setReferenceType("TRANSFER");
        outTxn.setReferenceId(transferGroupId);
        transactionRepository.save(outTxn);

        InventoryTransaction inTxn = newTxn(organizationId, request.productId(), request.toLocationId(),
                TransactionType.TRANSFER, request.qty(), product.getCostAvg(), destBefore, destAfter);
        inTxn.setReferenceType("TRANSFER");
        inTxn.setReferenceId(transferGroupId);
        transactionRepository.save(inTxn);

        outboxWriter.append("InventoryTransaction", transferGroupId, "InventoryTransferred", payload(
                "product_id", request.productId(), "from_location_id", request.fromLocationId(),
                "to_location_id", request.toLocationId(), "qty", request.qty()));

        return outTxn;
    }

    @Transactional
    public InventoryTransaction adjust(AdjustmentRequest request) {
        UUID organizationId = TenantContext.getOrganizationId();
        requireLocationScope(request.locationId());
        Product product = requireProduct(organizationId, request.productId());

        if (request.deltaQty().abs().compareTo(largeAdjustmentThreshold) > 0
                && !TenantContext.hasPermission("inventory.approve")) {
            throw Exceptions.forbiddenPermission("inventory.approve");
        }

        Stock stock = stockService.lockOrCreate(organizationId, request.productId(), request.locationId());
        BigDecimal before = stock.getQuantityOnHand();
        BigDecimal after = before.add(request.deltaQty());
        if (after.signum() < 0) {
            throw Exceptions.validation("Adjustment would result in negative stock");
        }
        stock.setQuantityOnHand(after);

        InventoryTransaction txn = newTxn(organizationId, request.productId(), request.locationId(),
                TransactionType.ADJUSTMENT, request.deltaQty().abs(), product.getCostAvg(), before, after);
        transactionRepository.save(txn);

        outboxWriter.append("InventoryTransaction", txn.getId(), "InventoryAdjusted", payload(
                "product_id", request.productId(), "location_id", request.locationId(),
                "delta_qty", request.deltaQty(), "reason", request.reason() == null ? "" : request.reason()));

        return txn;
    }

    public Page<InventoryTransaction> history(UUID productId, UUID locationId, Pageable pageable) {
        return transactionRepository.findAllByOrganizationIdAndProductIdAndLocationIdOrderByCreatedAtDesc(
                TenantContext.getOrganizationId(), productId, locationId, pageable);
    }

    // -- helpers -----------------------------------------------------------------------------

    private Product requireProduct(UUID organizationId, UUID productId) {
        return productRepository.findByIdAndOrganizationId(productId, organizationId)
                .orElseThrow(() -> Exceptions.notFoundOrTenantMismatch("Product", productId));
    }

    private void requireLocationScope(UUID locationId) {
        if (!TenantContext.isLocationInScope(locationId)) {
            throw Exceptions.forbiddenLocationScope("Location " + locationId + " is outside your assigned scope");
        }
    }

    private InventoryTransaction newTxn(UUID organizationId, UUID productId, UUID locationId,
                                         TransactionType type, BigDecimal qty, BigDecimal unitCost,
                                         BigDecimal before, BigDecimal after) {
        InventoryTransaction txn = new InventoryTransaction();
        txn.setOrganizationId(organizationId);
        txn.setProductId(productId);
        txn.setLocationId(locationId);
        txn.setType(type);
        txn.setQty(qty);
        txn.setUnitCost(unitCost);
        txn.setBeforeQty(before);
        txn.setAfterQty(after);
        txn.setCreatedBy(TenantContext.getUserId());
        return txn;
    }

    private UUID upsertBatch(UUID organizationId, UUID productId, String batchNo,
                              java.time.LocalDate expiryDate, BigDecimal qty) {
        Batch batch = batchRepository.findAllByOrganizationIdAndProductId(organizationId, productId).stream()
                .filter(b -> b.getBatchNo().equals(batchNo))
                .findFirst()
                .orElseGet(() -> {
                    Batch b = new Batch();
                    b.setOrganizationId(organizationId);
                    b.setProductId(productId);
                    b.setBatchNo(batchNo);
                    b.setExpiryDate(expiryDate);
                    b.setReceivedQty(BigDecimal.ZERO);
                    b.setRemainingQty(BigDecimal.ZERO);
                    return b;
                });
        batch.setReceivedQty(batch.getReceivedQty().add(qty));
        batch.setRemainingQty(batch.getRemainingQty().add(qty));
        return batchRepository.save(batch).getId();
    }

    private static Map<String, Object> payload(Object... kv) {
        LinkedHashMap<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }
}
