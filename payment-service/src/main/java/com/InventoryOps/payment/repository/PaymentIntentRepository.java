package com.InventoryOps.payment.repository;

import com.InventoryOps.payment.entity.PaymentIntent;
import com.InventoryOps.payment.enums.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Every finder that serves a user-facing read is scoped by {@code organizationId} (Section 4:
 * repository layer mandates the tenant filter on every query). The two unscoped finders below are
 * deliberate and documented: they serve provider webhooks and the reconciliation poller, neither of
 * which has a tenant context — a provider payout id is globally unique and IS the lookup key, and
 * the organization is then derived from the row it resolves to, never from the caller.
 */
@Repository
public interface PaymentIntentRepository extends JpaRepository<PaymentIntent, Long> {

    Optional<PaymentIntent> findByOrganizationIdAndPaymentIntentId(UUID organizationId, String paymentIntentId);

    Optional<PaymentIntent> findByOrganizationIdAndIdempotencyKey(UUID organizationId, String idempotencyKey);

    List<PaymentIntent> findByOrganizationIdAndReferenceId(UUID organizationId, String referenceId);

    Page<PaymentIntent> findByOrganizationIdOrderByCreatedAtDesc(UUID organizationId, Pageable pageable);

    List<PaymentIntent> findByOrganizationIdAndPayoutBatch_BatchId(UUID organizationId, String batchId);

    /** Webhook path — provider payout id is the provider's globally unique handle. */
    Optional<PaymentIntent> findByProviderPayoutId(String providerPayoutId);

    /** Reconciliation poller — runs on a background thread with no tenant context by design. */
    List<PaymentIntent> findTop200ByStatusInAndUpdatedAtBefore(
            List<PaymentStatus> statuses, LocalDateTime olderThan);
}
