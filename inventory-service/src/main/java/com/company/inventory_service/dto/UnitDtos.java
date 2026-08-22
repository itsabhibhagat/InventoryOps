package com.company.inventory_service.dto;

import com.company.inventory_service.domain.Unit;
import jakarta.validation.constraints.NotBlank;

import java.util.UUID;

public final class UnitDtos {
    private UnitDtos() {
    }

    public record CreateRequest(@NotBlank String code, @NotBlank String name) {
    }

    public record UpdateRequest(@NotBlank String name) {
    }

    public record Response(UUID id, String code, String name) {
        public static Response from(Unit u) {
            return new Response(u.getId(), u.getCode(), u.getName());
        }
    }
}
