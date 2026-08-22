package com.company.inventory_service.domain;

import com.company.inventory_service.domain.enums.TransactionType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Immutable ledger row. Every stock movement is one of these; current stock is a fold over them
 * (architecture doc Section 11 — this is the traceability mechanism, Section 2C). Rows are never
 * updated or deleted after creation.
 */
@Entity
@Table(name = "inventory_transaction")
@Getter
@Setter
@NoArgsConstructor
public class InventoryTransaction extends BaseEntity {

    private UUID productId;
    private UUID locationId;

    @Enumerated(EnumType.STRING)
    private TransactionType type;

    private BigDecimal qty;
    private BigDecimal unitCost;

    private UUID batchId;
    private UUID activityId;

    /** Employees/Payroll's business code (e.g. "EMP-1001"), not this service's own UUID scheme. */
    private String employeeId;

    private String referenceType;
    private UUID referenceId;

    private BigDecimal beforeQty;
    private BigDecimal afterQty;

    private String idempotencyKey;
    private UUID createdBy;
}
