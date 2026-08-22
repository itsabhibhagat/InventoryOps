package com.company.inventory_service.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

/** Dedicated first-class entity per architecture doc Section 2D. */
@Entity
@Table(name = "wastage")
@Getter
@Setter
@NoArgsConstructor
public class Wastage extends BaseEntity {

    private UUID productId;
    private UUID locationId;
    private BigDecimal qty;
    private BigDecimal cost;
    private String reasonCode;

    /** Employees/Payroll's business code (e.g. "EMP-1001"), not this service's own UUID scheme. */
    private String employeeId;
    private UUID activityId;
    private UUID evidenceFileId;
    private UUID inventoryTxnId;
}
