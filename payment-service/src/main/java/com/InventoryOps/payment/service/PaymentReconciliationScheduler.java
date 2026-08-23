package com.InventoryOps.payment.service;

import com.InventoryOps.payment.entity.PaymentIntent;
import com.InventoryOps.payment.enums.PaymentStatus;
import com.InventoryOps.payment.repository.PaymentIntentRepository;
import com.InventoryOps.payment.service.provider.PaymentProviderAdapter;
import com.InventoryOps.payment.service.provider.PaymentProviderFactory;
import com.InventoryOps.payment.service.provider.ProviderResponse;
import com.InventoryOps.payment.service.provider.ProviderTimeoutException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Asks the provider what actually happened to payouts that have gone quiet.
 *
 * <p>Section 14 lists reconciliation as a Payment Service responsibility, and the adapter already
 * had a {@code checkPayoutStatus} method — but nothing ever called it. Webhooks get lost: a
 * deployment restarts mid-delivery, a signature check rejects a malformed retry, the provider gives
 * up after N attempts. Without this sweep, those payouts sit in INITIATED forever, Payroll never
 * marks the payslip paid, and nobody finds out until an employee asks where their salary is.
 *
 * <p>Runs without a tenant context by design: it is a platform job over every organization's stuck
 * payouts, and it resolves each one's organization from the row rather than from a caller.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentReconciliationScheduler {

    private static final List<PaymentStatus> NON_TERMINAL = List.of(
            PaymentStatus.CREATED, PaymentStatus.INITIATED, PaymentStatus.PROCESSING);

    private final PaymentIntentRepository paymentIntentRepository;
    private final PaymentProviderFactory paymentProviderFactory;
    private final PaymentService paymentService;

    @Value("${app.payment.reconciliation.stale-after-minutes:15}")
    private long staleAfterMinutes;

    @Value("${app.payment.reconciliation.enabled:true}")
    private boolean enabled;

    @Scheduled(fixedDelayString = "${app.payment.reconciliation.fixed-delay-ms:300000}",
            initialDelayString = "${app.payment.reconciliation.initial-delay-ms:60000}")
    public void reconcileStalePayouts() {
        if (!enabled) {
            return;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(staleAfterMinutes);
        List<PaymentIntent> stale =
                paymentIntentRepository.findTop200ByStatusInAndUpdatedAtBefore(NON_TERMINAL, cutoff);
        if (stale.isEmpty()) {
            return;
        }
        log.info("Reconciling {} payout(s) with no provider update since {}", stale.size(), cutoff);

        for (PaymentIntent intent : stale) {
            try {
                reconcileOne(intent);
            } catch (ProviderTimeoutException e) {
                log.warn("Provider unreachable while reconciling {} — will retry next sweep: {}",
                        intent.getPaymentIntentId(), e.getMessage());
            } catch (Exception e) {
                log.error("Reconciliation failed for {}: {}", intent.getPaymentIntentId(), e.getMessage());
            }
        }
    }

    private void reconcileOne(PaymentIntent intent) {
        if (intent.getProviderPayoutId() == null) {
            // Reserved but never reached the provider: nothing was sent, so it is safe to close out.
            // (An intent that DID reach the provider always has a payout id or the unknown-outcome
            // flag set, and the flagged ones are handled below.)
            if (Boolean.TRUE.equals(intent.isProviderOutcomeUnknown())) {
                log.warn("Payout {} has unknown outcome and no provider id — needs manual review "
                        + "against the provider dashboard", intent.getPaymentIntentId());
                return;
            }
            markAbandoned(intent);
            return;
        }

        PaymentProviderAdapter adapter = paymentProviderFactory.getAdapter(intent.getProviderType());
        ProviderResponse response = adapter.checkPayoutStatus(intent.getProviderPayoutId());

        String providerStatus = switch (response.status()) {
            case "COMPLETED" -> "processed";
            case "REVERSED" -> "reversed";
            case "FAILED" -> "failed";
            default -> "processing";
        };

        // Reuse the webhook path so a reconciled result and a webhook result apply the exact same
        // transitions and publish the exact same events — one code path, one behaviour.
        paymentService.handleProviderWebhook(
                intent.getProviderPayoutId(), providerStatus, response.failureReason());
        markReconciled(intent.getId());
    }

    // Deliberately not @Transactional: these are called from reconcileOne within the same bean, and
    // a self-invoked @Transactional method is not proxied by Spring — the annotation would be
    // decorative. Each is a single repository save, which carries its own transaction.
    private void markReconciled(Long intentId) {
        paymentIntentRepository.findById(intentId).ifPresent(intent -> {
            intent.setReconciledAt(LocalDateTime.now());
            paymentIntentRepository.save(intent);
        });
    }

    private void markAbandoned(PaymentIntent intent) {
        PaymentIntent managed = paymentIntentRepository.findById(intent.getId()).orElse(null);
        if (managed == null || managed.getStatus() != PaymentStatus.CREATED) {
            return;
        }
        managed.setStatus(PaymentStatus.FAILED);
        managed.setFailureReason("Never dispatched to provider; closed out by reconciliation");
        managed.setReconciledAt(LocalDateTime.now());
        paymentIntentRepository.save(managed);
        log.warn("Payout {} was reserved but never dispatched — marked FAILED so it can be re-run",
                managed.getPaymentIntentId());
    }
}
