package com.InventoryOps.payment.repository;

import com.InventoryOps.payment.entity.PaymentIntent;
import com.InventoryOps.payment.entity.PaymentRefund;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentRefundRepository extends JpaRepository<PaymentRefund, Long> {
    List<PaymentRefund> findByPaymentIntent(PaymentIntent paymentIntent);
    Optional<PaymentRefund> findByOrganizationIdAndRefundId(java.util.UUID organizationId, String refundId);
}
