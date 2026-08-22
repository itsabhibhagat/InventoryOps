package com.company.inventory_service.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Current stock balance — derived/maintained from {@link InventoryTransaction}s (architecture doc
 * Section 11). The row itself is a materialized fold, never the source of truth by itself.
 */
@Entity
@Table(name = "stock")
@Getter
@Setter
@NoArgsConstructor
@EntityListeners(AuditingEntityListener.class)
public class Stock {

    @EmbeddedId
    private StockId id;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    private BigDecimal quantityOnHand = BigDecimal.ZERO;

    private BigDecimal reorderLevel = BigDecimal.ZERO;

    @Version
    private Long version;

    @LastModifiedDate
    private Instant updatedAt;

    public Stock(UUID organizationId, UUID productId, UUID locationId) {
        this.organizationId = organizationId;
        this.id = new StockId(productId, locationId);
    }
}
