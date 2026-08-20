package com.InventoryOps.payroll.entity;

import com.InventoryOps.payroll.enums.CalculationType;
import com.InventoryOps.payroll.enums.ComponentType;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

@Entity
@Table(name = "salary_component")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SalaryComponent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "salary_structure_id", nullable = false)
    private SalaryStructure salaryStructure;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ComponentType componentType;

    @Column(nullable = false, length = 100)
    private String componentName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CalculationType calculationType;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal value;
}
