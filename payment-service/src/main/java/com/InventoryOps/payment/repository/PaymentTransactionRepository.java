package com.InventoryOps.payment.repository;

import com.InventoryOps.payment.entity.PaymentIntent;
import com.InventoryOps.payment.entity.PaymentTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, Long> {
    List<PaymentTransaction> findByPaymentIntentOrderByCreatedAtDesc(PaymentIntent paymentIntent);
    Optional<PaymentTransaction> findByProviderReference(String providerReference);
    Optional<PaymentTransaction> findByTransactionId(String transactionId);
}
