package com.InventoryOps.payroll.service;

import com.InventoryOps.payroll.dto.SalaryComponentRequest;
import com.InventoryOps.payroll.dto.SalaryStructureCreateRequest;
import com.InventoryOps.payroll.dto.SalaryStructureResponse;
import com.InventoryOps.payroll.entity.EmployeeRef;
import com.InventoryOps.payroll.entity.SalaryComponent;
import com.InventoryOps.payroll.entity.SalaryStructure;
import com.InventoryOps.payroll.exception.ResourceNotFoundException;
import com.InventoryOps.payroll.repository.EmployeeRefRepository;
import com.InventoryOps.payroll.repository.SalaryStructureRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class SalaryStructureService {

    private final SalaryStructureRepository salaryStructureRepository;
    private final EmployeeRefRepository employeeRefRepository;

    @Transactional
    public SalaryStructureResponse createStructure(SalaryStructureCreateRequest request) {
        EmployeeRef ref = employeeRefRepository.findByEmployeeId(request.employeeId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Employee not found: " + request.employeeId()));

        // Deactivate any existing active structure
        salaryStructureRepository.findByEmployeeRefAndActiveTrue(ref)
                .ifPresent(existing -> {
                    existing.setActive(false);
                    existing.setEffectiveTo(request.effectiveFrom().minusDays(1));
                    salaryStructureRepository.save(existing);
                });

        SalaryStructure structure = SalaryStructure.builder()
                .employeeRef(ref)
                .basicSalary(request.basicSalary())
                .effectiveFrom(request.effectiveFrom())
                .effectiveTo(request.effectiveTo())
                .active(true)
                .components(new ArrayList<>())
                .build();

        if (request.components() != null) {
            for (SalaryComponentRequest compReq : request.components()) {
                SalaryComponent component = SalaryComponent.builder()
                        .salaryStructure(structure)
                        .componentType(compReq.componentType())
                        .componentName(compReq.componentName())
                        .calculationType(compReq.calculationType())
                        .value(compReq.value())
                        .build();
                structure.getComponents().add(component);
            }
        }

        SalaryStructure saved = salaryStructureRepository.save(structure);
        log.info("Created salary structure {} for employee {}", saved.getId(), request.employeeId());
        return SalaryStructureResponse.from(saved);
    }

    public SalaryStructureResponse getActiveStructure(String employeeId) {
        EmployeeRef ref = employeeRefRepository.findByEmployeeId(employeeId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Employee not found: " + employeeId));
        SalaryStructure structure = salaryStructureRepository.findByEmployeeRefAndActiveTrue(ref)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No active salary structure for: " + employeeId));
        return SalaryStructureResponse.from(structure);
    }

    @Transactional
    public SalaryStructureResponse updateStructure(Long structureId, SalaryStructureCreateRequest request) {
        SalaryStructure structure = salaryStructureRepository.findById(structureId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Salary structure not found: " + structureId));

        structure.setBasicSalary(request.basicSalary());
        structure.setEffectiveFrom(request.effectiveFrom());
        structure.setEffectiveTo(request.effectiveTo());

        // Replace components
        structure.getComponents().clear();
        if (request.components() != null) {
            for (SalaryComponentRequest compReq : request.components()) {
                SalaryComponent component = SalaryComponent.builder()
                        .salaryStructure(structure)
                        .componentType(compReq.componentType())
                        .componentName(compReq.componentName())
                        .calculationType(compReq.calculationType())
                        .value(compReq.value())
                        .build();
                structure.getComponents().add(component);
            }
        }

        SalaryStructure saved = salaryStructureRepository.save(structure);
        log.info("Updated salary structure {}", structureId);
        return SalaryStructureResponse.from(saved);
    }

    @Transactional
    public void deactivateStructure(Long structureId) {
        SalaryStructure structure = salaryStructureRepository.findById(structureId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Salary structure not found: " + structureId));
        structure.setActive(false);
        salaryStructureRepository.save(structure);
        log.info("Deactivated salary structure {}", structureId);
    }
}
