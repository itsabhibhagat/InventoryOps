package com.company.inventory_service.dto;

import com.company.inventory_service.domain.Product;
import com.company.inventory_service.domain.enums.ProductType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public final class ProductDtos {
    private ProductDtos() {
    }

    public record CreateRequest(
            @NotBlank String sku,
            @NotBlank String name,
            UUID categoryId,
            UUID unitId,
            @NotNull ProductType type,
            boolean isBatchTracked,
            boolean isExpiryTracked,
            Map<String, Object> customAttributes) {
    }

    /** Partial update — any null field is left unchanged. Set {@code isActive: false} to deactivate. */
    public record UpdateRequest(
            String name,
            UUID categoryId,
            UUID unitId,
            Boolean isBatchTracked,
            Boolean isExpiryTracked,
            Map<String, Object> customAttributes,
            Boolean isActive) {
    }

    public record Response(
            UUID id, String sku, String name, UUID categoryId, UUID unitId, ProductType type,
            boolean isBatchTracked, boolean isExpiryTracked, Map<String, Object> customAttributes,
            BigDecimal costAvg, boolean isActive, Instant createdAt, Instant updatedAt) {

        public static Response from(Product p) {
            return new Response(p.getId(), p.getSku(), p.getName(), p.getCategoryId(), p.getUnitId(),
                    p.getType(), p.isBatchTracked(), p.isExpiryTracked(), p.getCustomAttributes(),
                    p.getCostAvg(), p.isActive(), p.getCreatedAt(), p.getUpdatedAt());
        }
    }
}
