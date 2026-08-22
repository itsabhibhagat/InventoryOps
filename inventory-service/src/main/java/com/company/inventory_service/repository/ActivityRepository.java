package com.company.inventory_service.repository;

import com.company.inventory_service.domain.Activity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ActivityRepository extends JpaRepository<Activity, UUID> {
    Optional<Activity> findByIdAndOrganizationId(UUID id, UUID organizationId);
}
