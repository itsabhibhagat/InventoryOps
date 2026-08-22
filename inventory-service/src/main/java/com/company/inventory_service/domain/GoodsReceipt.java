package com.company.inventory_service.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "goods_receipt")
@Getter
@Setter
@NoArgsConstructor
public class GoodsReceipt extends BaseEntity {

    private UUID purchaseOrderId;
    private Instant receivedAt = Instant.now();
    private UUID receivedBy;
}
