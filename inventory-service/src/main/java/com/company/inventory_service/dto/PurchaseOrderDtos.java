package com.company.inventory_service.dto;

import com.company.inventory_service.domain.PurchaseOrder;
import com.company.inventory_service.domain.PurchaseOrderItem;
import com.company.inventory_service.domain.enums.PurchaseOrderStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class PurchaseOrderDtos {
    private PurchaseOrderDtos() {
    }

    /** Statuses where a PO is still awaiting delivery and so can meaningfully be "overdue". */
    private static final Set<PurchaseOrderStatus> AWAITING_DELIVERY =
            Set.of(PurchaseOrderStatus.SUBMITTED, PurchaseOrderStatus.PARTIALLY_RECEIVED);

    public record ItemRequest(
            @NotNull UUID productId,
            @NotNull @DecimalMin("0.0001") BigDecimal qty,
            @NotNull @DecimalMin("0") BigDecimal unitPrice) {
    }

    public record CreateRequest(
            @NotNull UUID supplierId,
            @NotNull UUID locationId,
            /** Optional — a PO created without one is never flagged overdue. */
            LocalDate expectedDeliveryDate,
            @NotEmpty @Valid List<ItemRequest> items) {
    }

    public record ItemResponse(UUID id, UUID productId, BigDecimal qty, BigDecimal unitPrice, BigDecimal receivedQty) {
        public static ItemResponse from(PurchaseOrderItem i) {
            return new ItemResponse(i.getId(), i.getProductId(), i.getQty(), i.getUnitPrice(), i.getReceivedQty());
        }
    }

    public record Response(
            UUID id, UUID supplierId, UUID locationId, PurchaseOrderStatus status,
            LocalDate expectedDeliveryDate, boolean overdue,
            String delayReason, Instant delayReasonSetAt, UUID delayReasonSetBy,
            List<ItemResponse> items, Instant createdAt) {

        public static Response from(PurchaseOrder po, List<PurchaseOrderItem> items) {
            boolean overdue = AWAITING_DELIVERY.contains(po.getStatus())
                    && po.getExpectedDeliveryDate() != null
                    && po.getExpectedDeliveryDate().isBefore(LocalDate.now());
            return new Response(po.getId(), po.getSupplierId(), po.getLocationId(), po.getStatus(),
                    po.getExpectedDeliveryDate(), overdue, po.getDelayReason(), po.getDelayReasonSetAt(),
                    po.getDelayReasonSetBy(), items.stream().map(ItemResponse::from).toList(), po.getCreatedAt());
        }
    }

    public record DelayReasonRequest(@NotBlank String reason) {
    }

    public record ReceiptLineRequest(
            @NotNull UUID purchaseOrderItemId,
            @NotNull @DecimalMin("0.0001") BigDecimal receivedQty,
            @NotNull @DecimalMin("0") BigDecimal unitCost) {
    }

    public record ReceiptRequest(@NotEmpty @Valid List<ReceiptLineRequest> lines) {
    }

    public record ReceiptResponse(UUID id, UUID purchaseOrderId, Instant receivedAt, PurchaseOrderStatus poStatus) {
    }
}
