package com.InventoryOps.payment.repository;

import com.InventoryOps.payment.entity.PaymentEventOutbox;
import com.InventoryOps.payment.enums.OutboxStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PaymentEventOutboxRepository extends JpaRepository<PaymentEventOutbox, Long> {
    List<PaymentEventOutbox> findTop100ByStatusOrderByCreatedAtAsc(OutboxStatus status);
    long countByStatus(OutboxStatus status);
}
