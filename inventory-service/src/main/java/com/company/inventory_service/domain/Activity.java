package com.company.inventory_service.domain;

import com.company.inventory_service.domain.enums.ActivityStatus;
import com.company.inventory_service.domain.enums.ActivityType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * Lightweight Job/Recipe/BOM anchor kept inside Inventory Service in Phase 1 (architecture doc
 * Section 11) — stock-out and labor transactions reference it for cost roll-up (Section 20).
 */
@Entity
@Table(name = "activity")
@Getter
@Setter
@NoArgsConstructor
public class Activity extends BaseEntity {

    @Enumerated(EnumType.STRING)
    private ActivityType type;

    private String name;
    private UUID locationId;

    @Enumerated(EnumType.STRING)
    private ActivityStatus status = ActivityStatus.OPEN;
}
