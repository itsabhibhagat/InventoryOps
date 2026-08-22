package com.company.inventory_service.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.HashMap;
import java.util.Map;

@Entity
@Table(name = "supplier")
@Getter
@Setter
@NoArgsConstructor
public class Supplier extends BaseEntity {

    private String name;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> contactInfo = new HashMap<>();

    private boolean isActive = true;
}
