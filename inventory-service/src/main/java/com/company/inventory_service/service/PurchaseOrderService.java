package com.company.inventory_service.service;

import com.company.inventory_service.domain.GoodsReceipt;
import com.company.inventory_service.domain.InventoryTransaction;
import com.company.inventory_service.domain.Product;
import com.company.inventory_service.domain.PurchaseOrder;
import com.company.inventory_service.domain.PurchaseOrderItem;
import com.company.inventory_service.domain.Stock;
import com.company.inventory_service.domain.enums.PurchaseOrderStatus;
import com.company.inventory_service.domain.enums.TransactionType;
import com.company.inventory_service.dto.PurchaseOrderDtos.CreateRequest;
import com.company.inventory_service.dto.PurchaseOrderDtos.ItemRequest;
import com.company.inventory_service.dto.PurchaseOrderDtos.ReceiptLineRequest;
import com.company.inventory_service.dto.PurchaseOrderDtos.ReceiptRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.company.inventory_service.event.OutboxWriter;
import com.company.inventory_service.exception.Exceptions;
import com.company.inventory_service.repository.GoodsReceiptRepository;
import com.company.inventory_service.repository.ProductRepository;
import com.company.inventory_service.repository.PurchaseOrderItemRepository;
import com.company.inventory_service.repository.PurchaseOrderRepository;
import com.company.inventory_service.repository.InventoryTransactionRepository;
import com.company.inventory_service.tenant.TenantContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Purchasing (architecture doc Section 40 flows D & E: PO creation, goods receipt against a PO). */
@Service
public class PurchaseOrderService {

    private static final Logger log = LoggerFactory.getLogger(PurchaseOrderService.class);

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderItemRepository itemRepository;
    private final GoodsReceiptRepository goodsReceiptRepository;
    private final ProductRepository productRepository;
    private final StockService stockService;
    private final InventoryTransactionRepository transactionRepository;
    private final OutboxWriter outboxWriter;
    private final CostingService costingService;

    public PurchaseOrderService(PurchaseOrderRepository purchaseOrderRepository,
                                 PurchaseOrderItemRepository itemRepository,
                                 GoodsReceiptRepository goodsReceiptRepository,
                                 ProductRepository productRepository,
                                 StockService stockService,
                                 InventoryTransactionRepository transactionRepository,
                                 OutboxWriter outboxWriter,
                                 CostingService costingService) {
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.itemRepository = itemRepository;
        this.goodsReceiptRepository = goodsReceiptRepository;
        this.productRepository = productRepository;
        this.stockService = stockService;
        this.transactionRepository = transactionRepository;
        this.outboxWriter = outboxWriter;
        this.costingService = costingService;
    }

    @Transactional
    public PurchaseOrder create(CreateRequest request) {
        UUID organizationId = TenantContext.getOrganizationId();

        PurchaseOrder po = new PurchaseOrder();
        po.setOrganizationId(organizationId);
        po.setSupplierId(request.supplierId());
        po.setLocationId(request.locationId());
        po.setStatus(PurchaseOrderStatus.SUBMITTED);
        po.setCreatedBy(TenantContext.getUserId());
        po.setExpectedDeliveryDate(request.expectedDeliveryDate());
        purchaseOrderRepository.save(po);

        for (ItemRequest itemRequest : request.items()) {
            productRepository.findByIdAndOrganizationId(itemRequest.productId(), organizationId)
                    .orElseThrow(() -> Exceptions.notFoundOrTenantMismatch("Product", itemRequest.productId()));
            PurchaseOrderItem item = new PurchaseOrderItem();
            item.setOrganizationId(organizationId);
            item.setPurchaseOrderId(po.getId());
            item.setProductId(itemRequest.productId());
            item.setQty(itemRequest.qty());
            item.setUnitPrice(itemRequest.unitPrice());
            itemRepository.save(item);
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("purchase_order_id", po.getId());
        payload.put("supplier_id", request.supplierId());
        payload.put("location_id", request.locationId());
        payload.put("item_count", request.items().size());
        outboxWriter.append("PurchaseOrder", po.getId(), "PurchaseOrderCreated", payload);

        return po;
    }

    @Transactional
    public GoodsReceipt receive(UUID purchaseOrderId, ReceiptRequest request) {
        UUID organizationId = TenantContext.getOrganizationId();
        PurchaseOrder po = purchaseOrderRepository.findByIdAndOrganizationId(purchaseOrderId, organizationId)
                .orElseThrow(() -> Exceptions.notFoundOrTenantMismatch("PurchaseOrder", purchaseOrderId));
        if (po.getStatus() == PurchaseOrderStatus.RECEIVED || po.getStatus() == PurchaseOrderStatus.CANCELLED) {
            throw Exceptions.conflict("INVALID_PO_STATE", "Purchase order is " + po.getStatus() + " and cannot receive more goods");
        }

        List<PurchaseOrderItem> items = itemRepository.findAllByOrganizationIdAndPurchaseOrderId(organizationId, purchaseOrderId);
        Map<UUID, PurchaseOrderItem> itemsById = new LinkedHashMap<>();
        items.forEach(i -> itemsById.put(i.getId(), i));

        for (ReceiptLineRequest line : request.lines()) {
            PurchaseOrderItem item = itemsById.get(line.purchaseOrderItemId());
            if (item == null) {
                throw Exceptions.notFoundOrTenantMismatch("PurchaseOrderItem", line.purchaseOrderItemId());
            }
            BigDecimal newReceived = item.getReceivedQty().add(line.receivedQty());
            if (newReceived.compareTo(item.getQty()) > 0) {
                throw Exceptions.validation("Received quantity exceeds ordered quantity for product " + item.getProductId());
            }
            item.setReceivedQty(newReceived);
            itemRepository.save(item);

            Product product = productRepository.findByIdAndOrganizationId(item.getProductId(), organizationId)
                    .orElseThrow(() -> Exceptions.notFoundOrTenantMismatch("Product", item.getProductId()));

            Stock stock = stockService.lockOrCreate(organizationId, item.getProductId(), po.getLocationId());
            BigDecimal before = stock.getQuantityOnHand();
            BigDecimal after = before.add(line.receivedQty());
            stock.setQuantityOnHand(after);

            costingService.applyReceipt(product, before, line.receivedQty(), line.unitCost());

            InventoryTransaction txn = new InventoryTransaction();
            txn.setOrganizationId(organizationId);
            txn.setProductId(item.getProductId());
            txn.setLocationId(po.getLocationId());
            txn.setType(TransactionType.PURCHASE_RECEIPT);
            txn.setQty(line.receivedQty());
            txn.setUnitCost(line.unitCost());
            txn.setBeforeQty(before);
            txn.setAfterQty(after);
            txn.setReferenceType("PURCHASE_ORDER");
            txn.setReferenceId(po.getId());
            txn.setCreatedBy(TenantContext.getUserId());
            transactionRepository.save(txn);
        }

        boolean fullyReceived = itemRepository.findAllByOrganizationIdAndPurchaseOrderId(organizationId, purchaseOrderId)
                .stream().allMatch(i -> i.getReceivedQty().compareTo(i.getQty()) >= 0);
        po.setStatus(fullyReceived ? PurchaseOrderStatus.RECEIVED : PurchaseOrderStatus.PARTIALLY_RECEIVED);
        purchaseOrderRepository.save(po);

        GoodsReceipt receipt = new GoodsReceipt();
        receipt.setOrganizationId(organizationId);
        receipt.setPurchaseOrderId(purchaseOrderId);
        receipt.setReceivedBy(TenantContext.getUserId());
        goodsReceiptRepository.save(receipt);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("purchase_order_id", purchaseOrderId);
        payload.put("goods_receipt_id", receipt.getId());
        payload.put("po_status", po.getStatus().name());
        outboxWriter.append("GoodsReceipt", receipt.getId(), "InventoryStockReceived", payload);

        return receipt;
    }

    public Page<PurchaseOrder> list(Pageable pageable) {
        return purchaseOrderRepository.findAllByOrganizationIdOrderByCreatedAtDesc(TenantContext.getOrganizationId(), pageable);
    }

    public PurchaseOrder get(UUID id) {
        return purchaseOrderRepository.findByIdAndOrganizationId(id, TenantContext.getOrganizationId())
                .orElseThrow(() -> Exceptions.notFoundOrTenantMismatch("PurchaseOrder", id));
    }

    public List<PurchaseOrderItem> items(UUID purchaseOrderId) {
        return itemRepository.findAllByOrganizationIdAndPurchaseOrderId(TenantContext.getOrganizationId(), purchaseOrderId);
    }

    /** Only DRAFT/SUBMITTED can be cancelled — once anything's been received, cancelling the
     * remainder isn't a safe no-op operation (it would need its own return/close-out flow), so
     * that's deliberately out of scope here rather than half-implemented. */
    @Transactional
    public PurchaseOrder cancel(UUID id) {
        PurchaseOrder po = get(id);
        if (po.getStatus() != PurchaseOrderStatus.DRAFT && po.getStatus() != PurchaseOrderStatus.SUBMITTED) {
            throw Exceptions.conflict("INVALID_PO_STATE",
                    "Purchase order is " + po.getStatus() + " and cannot be cancelled");
        }
        po.setStatus(PurchaseOrderStatus.CANCELLED);
        purchaseOrderRepository.save(po);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("purchase_order_id", po.getId());
        outboxWriter.append("PurchaseOrder", po.getId(), "PurchaseOrderCancelled", payload);

        return po;
    }

    /**
     * POs still awaiting delivery whose expected date has already passed — the "PO delayed"
     * exception rule (architecture doc Section 2B/21), surfaced pull-based to whoever calls this
     * with {@code inventory.view}, the same pattern as {@code StockService.belowReorderLevel}.
     * Deliberately not a proactive background push: unlike the outbox relay, this table is real
     * tenant business data under RLS, and Inventory Service doesn't own the list of organizations
     * needed to sweep across all of them from an unauthenticated background thread.
     */
    public List<PurchaseOrder> overdue() {
        UUID organizationId = TenantContext.getOrganizationId();
        List<PurchaseOrder> overdue = purchaseOrderRepository.findOverdue(organizationId,
                List.of(PurchaseOrderStatus.SUBMITTED, PurchaseOrderStatus.PARTIALLY_RECEIVED), LocalDate.now());
        if (!overdue.isEmpty()) {
            log.warn("Org {} has {} overdue purchase order(s): {}", organizationId, overdue.size(),
                    overdue.stream().map(po -> po.getId().toString()).toList());
        }
        return overdue;
    }

    /** Records why a delivery is late — visible to any authorized viewer via the PO's Response from then on. */
    @Transactional
    public PurchaseOrder setDelayReason(UUID id, String reason) {
        PurchaseOrder po = get(id);
        po.setDelayReason(reason);
        po.setDelayReasonSetAt(Instant.now());
        po.setDelayReasonSetBy(TenantContext.getUserId());
        return purchaseOrderRepository.save(po);
    }
}
