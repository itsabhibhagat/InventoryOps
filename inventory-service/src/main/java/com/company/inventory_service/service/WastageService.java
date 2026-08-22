package com.company.inventory_service.service;

import com.company.inventory_service.domain.InventoryTransaction;
import com.company.inventory_service.domain.Product;
import com.company.inventory_service.domain.Stock;
import com.company.inventory_service.domain.Wastage;
import com.company.inventory_service.domain.enums.TransactionType;
import com.company.inventory_service.dto.WastageDtos.CreateRequest;
import com.company.inventory_service.event.OutboxWriter;
import com.company.inventory_service.exception.Exceptions;
import com.company.inventory_service.repository.InventoryTransactionRepository;
import com.company.inventory_service.repository.ProductRepository;
import com.company.inventory_service.repository.WastageRepository;
import com.company.inventory_service.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Wastage as a first-class entity (architecture doc Section 2D). Recording wastage both removes the
 * stock (it's a real InventoryTransaction) and creates the dedicated Wastage record for reporting.
 * A rule-based alert (Section 21: "wastage > threshold") is evaluated synchronously right after —
 * simple SQL aggregation over a rolling window, no AI, per the platform's guiding constraint.
 */
@Service
public class WastageService {

    private static final Logger log = LoggerFactory.getLogger(WastageService.class);

    private final ProductRepository productRepository;
    private final StockService stockService;
    private final InventoryTransactionRepository transactionRepository;
    private final WastageRepository wastageRepository;
    private final OutboxWriter outboxWriter;
    private final BatchAllocationService batchAllocationService;
    private final BigDecimal alertThresholdQty;

    public WastageService(ProductRepository productRepository, StockService stockService,
                           InventoryTransactionRepository transactionRepository,
                           WastageRepository wastageRepository, OutboxWriter outboxWriter,
                           BatchAllocationService batchAllocationService,
                           @Value("${app.wastage.default-alert-threshold-qty:50}") BigDecimal alertThresholdQty) {
        this.productRepository = productRepository;
        this.stockService = stockService;
        this.transactionRepository = transactionRepository;
        this.wastageRepository = wastageRepository;
        this.outboxWriter = outboxWriter;
        this.batchAllocationService = batchAllocationService;
        this.alertThresholdQty = alertThresholdQty;
    }

    @Transactional
    public Wastage record(CreateRequest request) {
        UUID organizationId = TenantContext.getOrganizationId();
        if (!TenantContext.isLocationInScope(request.locationId())) {
            throw Exceptions.forbiddenLocationScope("Location " + request.locationId() + " is outside your assigned scope");
        }
        Product product = productRepository.findByIdAndOrganizationId(request.productId(), organizationId)
                .orElseThrow(() -> Exceptions.notFoundOrTenantMismatch("Product", request.productId()));

        Stock stock = stockService.lockOrCreate(organizationId, request.productId(), request.locationId());
        BigDecimal before = stock.getQuantityOnHand();
        if (before.compareTo(request.qty()) < 0) {
            throw Exceptions.insufficientStock(request.productId().toString(), request.locationId().toString());
        }
        BigDecimal cost = request.qty().multiply(product.getCostAvg());

        // Same FEFO batch draw-down as stock-out (BatchAllocationService) — wastage removes real
        // physical units too, and Batch.remainingQty must stay consistent for batch-tracked
        // products. May produce more than one ledger row if the wasted qty spans batches; the
        // Wastage record itself stays a single aggregate row referencing the first one (its
        // inventory_txn_id FK is single-valued) — full per-batch detail is still in
        // InventoryTransaction for traceability.
        List<BatchAllocationService.Allocation> allocations =
                batchAllocationService.allocate(organizationId, product, request.qty());

        InventoryTransaction firstTxn = null;
        BigDecimal running = before;
        for (BatchAllocationService.Allocation allocation : allocations) {
            BigDecimal rowBefore = running;
            BigDecimal rowAfter = running.subtract(allocation.qty());
            InventoryTransaction txn = new InventoryTransaction();
            txn.setOrganizationId(organizationId);
            txn.setProductId(request.productId());
            txn.setLocationId(request.locationId());
            txn.setType(TransactionType.WASTAGE);
            txn.setQty(allocation.qty());
            txn.setUnitCost(product.getCostAvg());
            txn.setBatchId(allocation.batchId());
            txn.setBeforeQty(rowBefore);
            txn.setAfterQty(rowAfter);
            txn.setActivityId(request.activityId());
            txn.setEmployeeId(request.employeeId());
            txn.setCreatedBy(TenantContext.getUserId());
            transactionRepository.save(txn);
            if (firstTxn == null) {
                firstTxn = txn;
            }
            running = rowAfter;
        }
        BigDecimal after = running;
        stock.setQuantityOnHand(after);

        Wastage wastage = new Wastage();
        wastage.setOrganizationId(organizationId);
        wastage.setProductId(request.productId());
        wastage.setLocationId(request.locationId());
        wastage.setQty(request.qty());
        wastage.setCost(cost);
        wastage.setReasonCode(request.reasonCode());
        wastage.setEmployeeId(request.employeeId());
        wastage.setActivityId(request.activityId());
        wastage.setEvidenceFileId(request.evidenceFileId());
        wastage.setInventoryTxnId(firstTxn.getId());
        wastageRepository.save(wastage);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("wastage_id", wastage.getId());
        payload.put("product_id", request.productId());
        payload.put("location_id", request.locationId());
        payload.put("qty", request.qty());
        payload.put("cost", cost);
        payload.put("reason_code", request.reasonCode());
        payload.put("employee_id", request.employeeId());
        payload.put("activity_id", request.activityId());
        outboxWriter.append("Wastage", wastage.getId(), "InventoryWastageRecorded", payload);

        checkThreshold(organizationId, request.locationId());

        return wastage;
    }

    public Page<Wastage> list(Pageable pageable) {
        return wastageRepository.findAllByOrganizationIdOrderByCreatedAtDesc(TenantContext.getOrganizationId(), pageable);
    }

    private void checkThreshold(UUID organizationId, UUID locationId) {
        BigDecimal rollingQty = wastageRepository.sumQtySince(
                organizationId, locationId, Instant.now().minus(24, ChronoUnit.HOURS));
        if (rollingQty.compareTo(alertThresholdQty) > 0) {
            log.warn("Wastage alert: org={} location={} 24h qty={} exceeds threshold={} — notify manager",
                    organizationId, locationId, rollingQty, alertThresholdQty);
        }
    }
}
