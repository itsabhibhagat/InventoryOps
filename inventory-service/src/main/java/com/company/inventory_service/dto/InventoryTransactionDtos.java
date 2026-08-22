package com.company.inventory_service.dto;

import com.company.inventory_service.domain.InventoryTransaction;
import com.company.inventory_service.domain.enums.TransactionType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class InventoryTransactionDtos {
    private InventoryTransactionDtos() {
    }

    public record StockInRequest(
            @NotNull UUID productId,
            @NotNull UUID locationId,
            @NotNull @DecimalMin(value = "0.0001") BigDecimal qty,
            @NotNull @DecimalMin("0") BigDecimal unitCost,
            String batchNo,
            LocalDate expiryDate,
            String referenceType,
            UUID referenceId) {
    }

    public record StockOutRequest(
            @NotNull UUID productId,
            @NotNull UUID locationId,
            @NotNull @DecimalMin(value = "0.0001") BigDecimal qty,
            UUID activityId,
            String employeeId,
            String referenceType,
            UUID referenceId) {
    }

    public record TransferRequest(
            @NotNull UUID productId,
            @NotNull UUID fromLocationId,
            @NotNull UUID toLocationId,
            @NotNull @DecimalMin(value = "0.0001") BigDecimal qty,
            String referenceType,
            UUID referenceId) {
    }

    public record AdjustmentRequest(
            @NotNull UUID productId,
            @NotNull UUID locationId,
            /** Signed delta: positive increases stock, negative decreases it. */
            @NotNull BigDecimal deltaQty,
            String reason) {
    }

    public record Response(
            UUID id, UUID productId, UUID locationId, TransactionType type, BigDecimal qty,
            BigDecimal unitCost, UUID batchId, UUID activityId, String employeeId,
            String referenceType, UUID referenceId, BigDecimal beforeQty, BigDecimal afterQty,
            Instant createdAt) {

        public static Response from(InventoryTransaction t) {
            return new Response(t.getId(), t.getProductId(), t.getLocationId(), t.getType(), t.getQty(),
                    t.getUnitCost(), t.getBatchId(), t.getActivityId(), t.getEmployeeId(),
                    t.getReferenceType(), t.getReferenceId(), t.getBeforeQty(), t.getAfterQty(), t.getCreatedAt());
        }
    }
}
