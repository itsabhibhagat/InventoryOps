package com.company.inventory_service.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "purchase_order_item")
@Getter
@Setter
@NoArgsConstructor
public class PurchaseOrderItem extends BaseEntity {

    private UUID purchaseOrderId;
    private UUID productId;
    private BigDecimal qty;
    private BigDecimal unitPrice;
    private BigDecimal receivedQty = BigDecimal.ZERO;
}
