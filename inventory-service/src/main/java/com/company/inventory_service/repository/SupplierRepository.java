package com.company.inventory_service.repository;

import com.company.inventory_service.domain.Supplier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SupplierRepository extends JpaRepository<Supplier, UUID> {
    Page<Supplier> findAllByOrganizationId(UUID organizationId, Pageable pageable);
    Optional<Supplier> findByIdAndOrganizationId(UUID id, UUID organizationId);
}
