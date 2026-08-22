package com.company.inventory_service.service;

import com.company.inventory_service.domain.Product;
import com.company.inventory_service.dto.ProductDtos;
import com.company.inventory_service.exception.Exceptions;
import com.company.inventory_service.repository.ProductRepository;
import com.company.inventory_service.tenant.TenantContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class ProductService {

    private final ProductRepository repository;

    public ProductService(ProductRepository repository) {
        this.repository = repository;
    }

    public Page<Product> list(Pageable pageable) {
        return repository.findAllByOrganizationId(TenantContext.getOrganizationId(), pageable);
    }

    @Transactional
    public Product create(ProductDtos.CreateRequest request) {
        UUID organizationId = TenantContext.getOrganizationId();
        if (repository.existsByOrganizationIdAndSku(organizationId, request.sku())) {
            throw Exceptions.conflict("DUPLICATE_SKU", "SKU '" + request.sku() + "' already exists");
        }
        Product product = new Product();
        product.setOrganizationId(organizationId);
        product.setSku(request.sku());
        product.setName(request.name());
        product.setCategoryId(request.categoryId());
        product.setUnitId(request.unitId());
        product.setType(request.type());
        product.setBatchTracked(request.isBatchTracked());
        product.setExpiryTracked(request.isExpiryTracked());
        if (request.customAttributes() != null) {
            product.setCustomAttributes(request.customAttributes());
        }
        return repository.save(product);
    }

    public Product get(UUID id) {
        return repository.findByIdAndOrganizationId(id, TenantContext.getOrganizationId())
                .orElseThrow(() -> Exceptions.notFoundOrTenantMismatch("Product", id));
    }

    @Transactional
    public Product update(UUID id, ProductDtos.UpdateRequest request) {
        Product product = get(id);
        if (request.name() != null) {
            product.setName(request.name());
        }
        if (request.categoryId() != null) {
            product.setCategoryId(request.categoryId());
        }
        if (request.unitId() != null) {
            product.setUnitId(request.unitId());
        }
        if (request.isBatchTracked() != null) {
            product.setBatchTracked(request.isBatchTracked());
        }
        if (request.isExpiryTracked() != null) {
            product.setExpiryTracked(request.isExpiryTracked());
        }
        if (request.customAttributes() != null) {
            product.setCustomAttributes(request.customAttributes());
        }
        if (request.isActive() != null) {
            product.setActive(request.isActive());
        }
        return repository.save(product);
    }
}
