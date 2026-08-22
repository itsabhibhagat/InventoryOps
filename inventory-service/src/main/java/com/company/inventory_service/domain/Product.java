package com.company.inventory_service.domain;

import com.company.inventory_service.domain.enums.ProductType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "product")
@Getter
@Setter
@NoArgsConstructor
public class Product extends BaseEntity {

    private String sku;
    private String name;
    private UUID categoryId;
    private UUID unitId;

    @Enumerated(EnumType.STRING)
    private ProductType type;

    private boolean isBatchTracked;
    private boolean isExpiryTracked;

    /** Absorbs industry-specific fields without schema churn (architecture doc Section 11). */
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> customAttributes = new HashMap<>();

    /** Weighted-average cost, the Phase 1 default valuation method (Section 20). */
    private BigDecimal costAvg = BigDecimal.ZERO;

    private boolean isActive = true;
}
