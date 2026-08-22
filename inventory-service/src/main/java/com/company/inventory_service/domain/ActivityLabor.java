package com.company.inventory_service.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

/** Labor cost snapshot for an activity: rate pulled from Payroll at entry time (Section 20). */
@Entity
@Table(name = "activity_labor")
@Getter
@Setter
@NoArgsConstructor
public class ActivityLabor extends BaseEntity {

    private UUID activityId;

    /** Employees/Payroll's business code (e.g. "EMP-1001"), not this service's own UUID scheme. */
    private String employeeId;
    private BigDecimal hours;
    private BigDecimal rateSnapshot;
}
