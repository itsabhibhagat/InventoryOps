package com.company.inventory_service.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "batch")
@Getter
@Setter
@NoArgsConstructor
public class Batch extends BaseEntity {

    private UUID productId;
    private String batchNo;
    private LocalDate expiryDate;
    private BigDecimal receivedQty;
    private BigDecimal remainingQty;
}
