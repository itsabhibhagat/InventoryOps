package com.company.inventory_service.dto;

import com.company.inventory_service.domain.Location;
import com.company.inventory_service.domain.enums.LocationType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public final class LocationDtos {
    private LocationDtos() {
    }

    public record CreateRequest(@NotNull LocationType type, @NotBlank String name) {
    }

    public record UpdateRequest(String name, Boolean isActive) {
    }

    public record Response(UUID id, LocationType type, String name, boolean isActive) {
        public static Response from(Location l) {
            return new Response(l.getId(), l.getType(), l.getName(), l.isActive());
        }
    }
}
