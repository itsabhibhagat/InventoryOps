package com.InventoryOps.authservice.repository;

import com.InventoryOps.authservice.entity.OrganizationServiceConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface OrganizationServiceConfigRepository
        extends JpaRepository<OrganizationServiceConfig, OrganizationServiceConfig.Id> {
    List<OrganizationServiceConfig> findById_OrganizationId(UUID organizationId);
}
