package com.company.inventory_service.dto;

import com.company.inventory_service.domain.Wastage;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class WastageDtos {
    private WastageDtos() {
    }

    public record CreateRequest(
            @NotNull UUID productId,
            @NotNull UUID locationId,
            @NotNull @DecimalMin(value = "0.0001") BigDecimal qty,
            @NotBlank String reasonCode,
            String employeeId,
            UUID activityId,
            UUID evidenceFileId) {
    }

    public record Response(
            UUID id, UUID productId, UUID locationId, BigDecimal qty, BigDecimal cost, String reasonCode,
            String employeeId, UUID activityId, UUID evidenceFileId, Instant createdAt) {

        public static Response from(Wastage w) {
            return new Response(w.getId(), w.getProductId(), w.getLocationId(), w.getQty(), w.getCost(),
                    w.getReasonCode(), w.getEmployeeId(), w.getActivityId(), w.getEvidenceFileId(), w.getCreatedAt());
        }
    }
}
