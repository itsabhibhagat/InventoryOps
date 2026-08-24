package com.InventoryOps.authservice.repository;

import com.InventoryOps.authservice.entity.Permission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface PermissionRepository extends JpaRepository<Permission, UUID> {
}
