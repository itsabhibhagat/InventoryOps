package com.company.inventory_service.dto;

import com.company.inventory_service.domain.Activity;
import com.company.inventory_service.domain.enums.ActivityStatus;
import com.company.inventory_service.domain.enums.ActivityType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

public final class ActivityDtos {
    private ActivityDtos() {
    }

    public record CreateRequest(@NotNull ActivityType type, @NotBlank String name, UUID locationId) {
    }

    public record Response(UUID id, ActivityType type, String name, UUID locationId, ActivityStatus status) {
        public static Response from(Activity a) {
            return new Response(a.getId(), a.getType(), a.getName(), a.getLocationId(), a.getStatus());
        }
    }

    public record LaborRequest(@NotBlank String employeeId, @NotNull @DecimalMin("0.01") BigDecimal hours) {
    }

    /** Deterministic cost roll-up (architecture doc Section 20) — no AI, plain SQL aggregation. */
    public record CostResponse(UUID activityId, BigDecimal materialCost, BigDecimal laborCost,
                                BigDecimal wastageCost, BigDecimal totalCost) {
    }
}
