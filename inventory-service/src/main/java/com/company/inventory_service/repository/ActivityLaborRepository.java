package com.company.inventory_service.repository;

import com.company.inventory_service.domain.ActivityLabor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ActivityLaborRepository extends JpaRepository<ActivityLabor, UUID> {
    List<ActivityLabor> findAllByOrganizationIdAndActivityId(UUID organizationId, UUID activityId);
}
