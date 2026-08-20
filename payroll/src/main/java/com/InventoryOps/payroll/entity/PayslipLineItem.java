package com.InventoryOps.payroll.entity;

import com.InventoryOps.payroll.enums.ComponentType;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

@Entity
@Table(name = "payslip_line_item")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PayslipLineItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payslip_id", nullable = false)
    private Payslip payslip;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ComponentType type;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(precision = 12, scale = 2)
    private BigDecimal masterAmount;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;
}
