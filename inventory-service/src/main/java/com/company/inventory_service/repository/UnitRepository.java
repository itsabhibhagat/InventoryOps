package com.company.inventory_service.repository;

import com.company.inventory_service.domain.Unit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UnitRepository extends JpaRepository<Unit, UUID> {
    List<Unit> findAllByOrganizationId(UUID organizationId);
    Optional<Unit> findByIdAndOrganizationId(UUID id, UUID organizationId);
}
