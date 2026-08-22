package com.company.inventory_service.service;

import com.company.inventory_service.domain.Location;
import com.company.inventory_service.domain.enums.LocationType;
import com.company.inventory_service.exception.Exceptions;
import com.company.inventory_service.repository.LocationRepository;
import com.company.inventory_service.tenant.TenantContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class LocationService {

    private final LocationRepository repository;

    public LocationService(LocationRepository repository) {
        this.repository = repository;
    }

    public Page<Location> list(Pageable pageable) {
        return repository.findAllByOrganizationId(TenantContext.getOrganizationId(), pageable);
    }

    @Transactional
    public Location create(LocationType type, String name) {
        UUID organizationId = TenantContext.getOrganizationId();
        if (repository.existsByOrganizationIdAndNameIgnoreCase(organizationId, name)) {
            throw Exceptions.conflict("DUPLICATE_LOCATION_NAME", "A location named '" + name + "' already exists");
        }
        Location location = new Location();
        location.setOrganizationId(organizationId);
        location.setType(type);
        location.setName(name);
        return repository.save(location);
    }

    public Location get(UUID id) {
        return repository.findByIdAndOrganizationId(id, TenantContext.getOrganizationId())
                .orElseThrow(() -> Exceptions.notFoundOrTenantMismatch("Location", id));
    }

    @Transactional
    public Location update(UUID id, String name, Boolean isActive) {
        Location location = get(id);
        if (name != null) {
            location.setName(name);
        }
        if (isActive != null) {
            location.setActive(isActive);
        }
        return repository.save(location);
    }
}
