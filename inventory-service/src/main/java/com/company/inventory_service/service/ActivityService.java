package com.company.inventory_service.service;

import com.company.inventory_service.client.PayrollServiceClient;
import com.company.inventory_service.domain.Activity;
import com.company.inventory_service.domain.ActivityLabor;
import com.company.inventory_service.domain.InventoryTransaction;
import com.company.inventory_service.domain.enums.TransactionType;
import com.company.inventory_service.dto.ActivityDtos.CostResponse;
import com.company.inventory_service.dto.ActivityDtos.CreateRequest;
import com.company.inventory_service.dto.ActivityDtos.LaborRequest;
import com.company.inventory_service.exception.Exceptions;
import com.company.inventory_service.repository.ActivityLaborRepository;
import com.company.inventory_service.repository.ActivityRepository;
import com.company.inventory_service.repository.InventoryTransactionRepository;
import com.company.inventory_service.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Job/Recipe/BOM anchor + deterministic cost roll-up (architecture doc Section 11 & 20). No new
 * microservice, no AI — plain transactional modeling and SQL aggregation, exactly as prescribed.
 */
@Service
public class ActivityService {

    private final ActivityRepository activityRepository;
    private final ActivityLaborRepository laborRepository;
    private final InventoryTransactionRepository transactionRepository;
    private final PayrollServiceClient payrollServiceClient;

    public ActivityService(ActivityRepository activityRepository, ActivityLaborRepository laborRepository,
                            InventoryTransactionRepository transactionRepository,
                            PayrollServiceClient payrollServiceClient) {
        this.activityRepository = activityRepository;
        this.laborRepository = laborRepository;
        this.transactionRepository = transactionRepository;
        this.payrollServiceClient = payrollServiceClient;
    }

    @Transactional
    public Activity create(CreateRequest request) {
        Activity activity = new Activity();
        activity.setOrganizationId(TenantContext.getOrganizationId());
        activity.setType(request.type());
        activity.setName(request.name());
        activity.setLocationId(request.locationId());
        return activityRepository.save(activity);
    }

    public Activity get(UUID id) {
        return activityRepository.findByIdAndOrganizationId(id, TenantContext.getOrganizationId())
                .orElseThrow(() -> Exceptions.notFoundOrTenantMismatch("Activity", id));
    }

    /** Rate is read-through from Employee Service and snapshotted, so historical job cost never drifts (Section 20). */
    @Transactional
    public ActivityLabor addLabor(UUID activityId, LaborRequest request) {
        UUID organizationId = TenantContext.getOrganizationId();
        Activity activity = get(activityId);

        BigDecimal rate = payrollServiceClient.getCurrentLaborRate(request.employeeId());

        ActivityLabor labor = new ActivityLabor();
        labor.setOrganizationId(organizationId);
        labor.setActivityId(activity.getId());
        labor.setEmployeeId(request.employeeId());
        labor.setHours(request.hours());
        labor.setRateSnapshot(rate);
        return laborRepository.save(labor);
    }

    public CostResponse cost(UUID activityId) {
        UUID organizationId = TenantContext.getOrganizationId();
        Activity activity = get(activityId);

        List<InventoryTransaction> movements = transactionRepository.findAllByOrganizationIdAndActivityId(organizationId, activityId);
        BigDecimal materialCost = movements.stream()
                .filter(t -> t.getType() == TransactionType.STOCK_OUT)
                .map(t -> t.getQty().multiply(t.getUnitCost()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal wastageCost = movements.stream()
                .filter(t -> t.getType() == TransactionType.WASTAGE)
                .map(t -> t.getQty().multiply(t.getUnitCost()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<ActivityLabor> labor = laborRepository.findAllByOrganizationIdAndActivityId(organizationId, activityId);
        BigDecimal laborCost = labor.stream()
                .map(l -> l.getHours().multiply(l.getRateSnapshot()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal total = materialCost.add(laborCost).add(wastageCost);
        return new CostResponse(activity.getId(), materialCost, laborCost, wastageCost, total);
    }
}
