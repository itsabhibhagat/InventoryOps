package com.InventoryOps.payroll.dto;

import com.InventoryOps.payroll.entity.SalaryComponent;
import com.InventoryOps.payroll.entity.SalaryStructure;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record SalaryStructureResponse(
    Long id,
    String employeeId,
    BigDecimal basicSalary,
    LocalDate effectiveFrom,
    LocalDate effectiveTo,
    boolean active,
    List<SalaryComponentResponse> components,
    LocalDateTime createdAt,
    LocalDateTime updatedAt
) {
    public record SalaryComponentResponse(
        Long id,
        String componentType,
        String componentName,
        String calculationType,
        BigDecimal value
    ) {
        public static SalaryComponentResponse from(SalaryComponent c) {
            return new SalaryComponentResponse(
                c.getId(), c.getComponentType().name(), c.getComponentName(),
                c.getCalculationType().name(), c.getValue()
            );
        }
    }

    public static SalaryStructureResponse from(SalaryStructure s) {
        return new SalaryStructureResponse(
            s.getId(), s.getEmployeeRef().getEmployeeId(), s.getBasicSalary(),
            s.getEffectiveFrom(), s.getEffectiveTo(), s.isActive(),
            s.getComponents().stream().map(SalaryComponentResponse::from).toList(),
            s.getCreatedAt(), s.getUpdatedAt()
        );
    }
}
