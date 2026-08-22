package com.company.inventory_service.dto;

import com.company.inventory_service.domain.Category;
import jakarta.validation.constraints.NotBlank;

import java.util.UUID;

public final class CategoryDtos {
    private CategoryDtos() {
    }

    public record CreateRequest(@NotBlank String name) {
    }

    public record UpdateRequest(@NotBlank String name) {
    }

    public record Response(UUID id, String name) {
        public static Response from(Category c) {
            return new Response(c.getId(), c.getName());
        }
    }
}
