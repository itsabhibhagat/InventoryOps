package com.company.inventory_service.service;

import com.company.inventory_service.domain.Category;
import com.company.inventory_service.exception.Exceptions;
import com.company.inventory_service.repository.CategoryRepository;
import com.company.inventory_service.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class CategoryService {

    private final CategoryRepository repository;

    public CategoryService(CategoryRepository repository) {
        this.repository = repository;
    }

    public List<Category> list() {
        return repository.findAllByOrganizationId(TenantContext.getOrganizationId());
    }

    @Transactional
    public Category create(String name) {
        Category category = new Category();
        category.setOrganizationId(TenantContext.getOrganizationId());
        category.setName(name);
        return repository.save(category);
    }

    public Category get(UUID id) {
        return repository.findByIdAndOrganizationId(id, TenantContext.getOrganizationId())
                .orElseThrow(() -> Exceptions.notFoundOrTenantMismatch("Category", id));
    }

    @Transactional
    public Category rename(UUID id, String name) {
        Category category = get(id);
        category.setName(name);
        return repository.save(category);
    }
}
