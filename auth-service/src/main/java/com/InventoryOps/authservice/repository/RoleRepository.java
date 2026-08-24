package com.InventoryOps.authservice.repository;

import com.InventoryOps.authservice.entity.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RoleRepository extends JpaRepository<Role, UUID> {
    /** System role templates (organizationId IS NULL), e.g. for signup's default Owner role. */
    Optional<Role> findByOrganizationIdIsNullAndName(String name);

    List<Role> findByOrganizationIdIsNull();
}
