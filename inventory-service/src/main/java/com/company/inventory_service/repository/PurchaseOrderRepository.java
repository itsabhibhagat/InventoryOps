package com.company.inventory_service.repository;

import com.company.inventory_service.domain.PurchaseOrder;
import com.company.inventory_service.domain.enums.PurchaseOrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, UUID> {
    Page<PurchaseOrder> findAllByOrganizationIdOrderByCreatedAtDesc(UUID organizationId, Pageable pageable);
    Optional<PurchaseOrder> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * POs still awaiting delivery whose expected delivery date has passed — backs
     * {@code GET /purchase-orders/overdue} (architecture doc Section 2B/21's "PO delayed" rule).
     */
    @Query("select po from PurchaseOrder po where po.organizationId = :organizationId "
            + "and po.status in :statuses and po.expectedDeliveryDate is not null "
            + "and po.expectedDeliveryDate < :today order by po.expectedDeliveryDate asc")
    List<PurchaseOrder> findOverdue(@Param("organizationId") UUID organizationId,
                                     @Param("statuses") List<PurchaseOrderStatus> statuses,
                                     @Param("today") LocalDate today);
}
