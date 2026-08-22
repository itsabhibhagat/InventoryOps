package com.company.inventory_service.repository;

import com.company.inventory_service.domain.Category;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepository extends JpaRepository<Category, UUID> {
    List<Category> findAllByOrganizationId(UUID organizationId);
    Optional<Category> findByIdAndOrganizationId(UUID id, UUID organizationId);
}
