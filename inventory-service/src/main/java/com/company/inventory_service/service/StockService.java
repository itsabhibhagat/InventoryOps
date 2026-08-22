package com.company.inventory_service.service;

import com.company.inventory_service.domain.Stock;
import com.company.inventory_service.exception.Exceptions;
import com.company.inventory_service.repository.StockRepository;
import com.company.inventory_service.tenant.TenantContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class StockService {

    private final StockRepository stockRepository;

    public StockService(StockRepository stockRepository) {
        this.stockRepository = stockRepository;
    }

    public Page<Stock> list(UUID organizationId, Pageable pageable) {
        return stockRepository.findAllByOrganizationId(organizationId, pageable);
    }

    /**
     * Locks (or creates, if this is the first movement ever for this product+location) the Stock
     * row for update, so concurrent movements against the same product+location serialize correctly.
     * Must be called from within an existing transaction.
     */
    @Transactional
    public Stock lockOrCreate(UUID organizationId, UUID productId, UUID locationId) {
        return stockRepository.lockForUpdate(organizationId, productId, locationId)
                .orElseGet(() -> stockRepository.save(new Stock(organizationId, productId, locationId)));
    }

    /**
     * Sets the reorder threshold that drives the "stock below reorder level" exception (architecture
     * doc Section 2B/21) — previously nothing in the API could ever set this above its default of 0,
     * so that rule could never actually fire.
     */
    @Transactional
    public Stock setReorderLevel(UUID productId, UUID locationId, BigDecimal reorderLevel) {
        if (!TenantContext.isLocationInScope(locationId)) {
            throw Exceptions.forbiddenLocationScope("Location " + locationId + " is outside your assigned scope");
        }
        if (reorderLevel.signum() < 0) {
            throw Exceptions.validation("reorderLevel must not be negative");
        }
        Stock stock = lockOrCreate(TenantContext.getOrganizationId(), productId, locationId);
        stock.setReorderLevel(reorderLevel);
        return stockRepository.save(stock);
    }

    public List<Stock> belowReorderLevel(UUID organizationId) {
        return stockRepository.findBelowReorderLevel(organizationId);
    }
}
