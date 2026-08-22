package com.company.inventory_service.service;

import com.company.inventory_service.domain.Unit;
import com.company.inventory_service.exception.Exceptions;
import com.company.inventory_service.repository.UnitRepository;
import com.company.inventory_service.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class UnitService {

    private final UnitRepository repository;

    public UnitService(UnitRepository repository) {
        this.repository = repository;
    }

    public List<Unit> list() {
        return repository.findAllByOrganizationId(TenantContext.getOrganizationId());
    }

    @Transactional
    public Unit create(String code, String name) {
        Unit unit = new Unit();
        unit.setOrganizationId(TenantContext.getOrganizationId());
        unit.setCode(code);
        unit.setName(name);
        return repository.save(unit);
    }

    public Unit get(UUID id) {
        return repository.findByIdAndOrganizationId(id, TenantContext.getOrganizationId())
                .orElseThrow(() -> Exceptions.notFoundOrTenantMismatch("Unit", id));
    }

    @Transactional
    public Unit rename(UUID id, String name) {
        Unit unit = get(id);
        unit.setName(name);
        return repository.save(unit);
    }
}
