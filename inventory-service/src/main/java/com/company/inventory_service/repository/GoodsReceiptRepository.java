package com.company.inventory_service.repository;

import com.company.inventory_service.domain.GoodsReceipt;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GoodsReceiptRepository extends JpaRepository<GoodsReceipt, UUID> {
    List<GoodsReceipt> findAllByOrganizationIdAndPurchaseOrderId(UUID organizationId, UUID purchaseOrderId);
}
