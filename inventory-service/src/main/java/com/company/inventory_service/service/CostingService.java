package com.company.inventory_service.service;

import com.company.inventory_service.domain.Product;
import com.company.inventory_service.repository.ProductRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Weighted-average product costing — the fixed Phase 1 valuation default (architecture doc Section
 * 20: "simplest to compute and sufficient for SME needs"). Shared by every code path that receives
 * stock (generic stock-in and PO goods receipt) so cost_avg is updated consistently.
 */
@Component
public class CostingService {

    private final ProductRepository productRepository;

    public CostingService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    public void applyReceipt(Product product, BigDecimal existingQty, BigDecimal incomingQty, BigDecimal incomingUnitCost) {
        BigDecimal existingValue = existingQty.multiply(product.getCostAvg());
        BigDecimal incomingValue = incomingQty.multiply(incomingUnitCost);
        BigDecimal totalQty = existingQty.add(incomingQty);
        BigDecimal newAvg = totalQty.signum() == 0
                ? BigDecimal.ZERO
                : existingValue.add(incomingValue).divide(totalQty, 4, RoundingMode.HALF_UP);
        product.setCostAvg(newAvg);
        productRepository.save(product);
    }
}
