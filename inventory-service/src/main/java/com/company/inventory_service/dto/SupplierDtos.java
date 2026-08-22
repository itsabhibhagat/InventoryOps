package com.company.inventory_service.dto;

import com.company.inventory_service.domain.Supplier;
import jakarta.validation.constraints.NotBlank;

import java.util.Map;
import java.util.UUID;

public final class SupplierDtos {
    private SupplierDtos() {
    }

    public record CreateRequest(@NotBlank String name, Map<String, Object> contactInfo) {
    }

    public record UpdateRequest(String name, Map<String, Object> contactInfo, Boolean isActive) {
    }

    public record Response(UUID id, String name, Map<String, Object> contactInfo, boolean isActive) {
        public static Response from(Supplier s) {
            return new Response(s.getId(), s.getName(), s.getContactInfo(), s.isActive());
        }
    }
}
