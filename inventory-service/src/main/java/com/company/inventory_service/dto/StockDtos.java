package com.company.inventory_service.dto;

import com.company.inventory_service.domain.Stock;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class StockDtos {
    private StockDtos() {
    }

    public record ReorderLevelRequest(@NotNull BigDecimal reorderLevel) {
    }

    public record Response(UUID productId, UUID locationId, BigDecimal quantityOnHand,
                            BigDecimal reorderLevel, Instant updatedAt) {
        public static Response from(Stock s) {
            return new Response(s.getId().getProductId(), s.getId().getLocationId(),
                    s.getQuantityOnHand(), s.getReorderLevel(), s.getUpdatedAt());
        }
    }
}
