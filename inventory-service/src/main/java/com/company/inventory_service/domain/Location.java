package com.company.inventory_service.domain;

import com.company.inventory_service.domain.enums.LocationType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "location")
@Getter
@Setter
@NoArgsConstructor
public class Location extends BaseEntity {

    @Enumerated(EnumType.STRING)
    private LocationType type;

    private String name;

    private boolean isActive = true;
}
