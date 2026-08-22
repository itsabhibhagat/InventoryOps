package com.company.inventory_service.domain;

import com.company.inventory_service.domain.enums.PurchaseOrderStatus;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "purchase_order")
@Getter
@Setter
@NoArgsConstructor
public class PurchaseOrder extends BaseEntity {

    private UUID supplierId;
    private UUID locationId;

    @Enumerated(EnumType.STRING)
    private PurchaseOrderStatus status = PurchaseOrderStatus.DRAFT;

    private UUID createdBy;

    /** When the supplier is expected to deliver. Optional — a PO without one is never "overdue". */
    private LocalDate expectedDeliveryDate;

    /** Why a delivery is late or didn't happen — recorded by whoever's chasing it up (architecture
     * doc Section 2B/21's "PO delayed" exception rule). */
    private String delayReason;
    private Instant delayReasonSetAt;
    private UUID delayReasonSetBy;
}
