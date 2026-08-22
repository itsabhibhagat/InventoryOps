package com.company.inventory_service.service;

import com.company.inventory_service.domain.Supplier;
import com.company.inventory_service.exception.Exceptions;
import com.company.inventory_service.repository.SupplierRepository;
import com.company.inventory_service.tenant.TenantContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

@Service
public class SupplierService {

    private final SupplierRepository repository;

    public SupplierService(SupplierRepository repository) {
        this.repository = repository;
    }

    public Page<Supplier> list(Pageable pageable) {
        return repository.findAllByOrganizationId(TenantContext.getOrganizationId(), pageable);
    }

    @Transactional
    public Supplier create(String name, Map<String, Object> contactInfo) {
        Supplier supplier = new Supplier();
        supplier.setOrganizationId(TenantContext.getOrganizationId());
        supplier.setName(name);
        if (contactInfo != null) {
            supplier.setContactInfo(contactInfo);
        }
        return repository.save(supplier);
    }

    public Supplier get(UUID id) {
        return repository.findByIdAndOrganizationId(id, TenantContext.getOrganizationId())
                .orElseThrow(() -> Exceptions.notFoundOrTenantMismatch("Supplier", id));
    }

    @Transactional
    public Supplier update(UUID id, String name, Map<String, Object> contactInfo, Boolean isActive) {
        Supplier supplier = get(id);
        if (name != null) {
            supplier.setName(name);
        }
        if (contactInfo != null) {
            supplier.setContactInfo(contactInfo);
        }
        if (isActive != null) {
            supplier.setActive(isActive);
        }
        return repository.save(supplier);
    }
}
