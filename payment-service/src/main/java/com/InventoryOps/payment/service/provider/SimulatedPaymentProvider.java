package com.InventoryOps.payment.service.provider;

import com.InventoryOps.payment.entity.PaymentIntent;
import com.InventoryOps.payment.entity.PaymentRefund;
import com.InventoryOps.payment.enums.PaymentProviderType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Development/test rail. Mirrors the real provider's <em>shape</em> rather than an optimistic happy
 * path: by default a payout comes back PROCESSING, exactly as a bank payout does, so the
 * webhook-and-reconciliation machinery is exercised locally instead of only in production.
 *
 * <p>Set {@code app.payment.simulate-instant-settlement=true} to get immediate COMPLETED responses
 * when a test needs a settled payment without a webhook.
 */
@Slf4j
@Component
public class SimulatedPaymentProvider implements PaymentProviderAdapter {

    private final boolean instantSettlement;

    public SimulatedPaymentProvider(
            @Value("${app.payment.simulate-instant-settlement:false}") boolean instantSettlement) {
        this.instantSettlement = instantSettlement;
    }

    @Override
    public ProviderPayeeRegistration registerPayee(ProviderPayoutRequest request) {
        return new ProviderPayeeRegistration(
                "sim_cont_" + UUID.randomUUID(), "sim_fa_" + UUID.randomUUID());
    }

    @Override
    public ProviderResponse initiatePayout(ProviderPayoutRequest request) {
        String payoutId = "SIM-" + UUID.randomUUID();
        log.info("[SIMULATED] payout {} of {} {} to {} (intent {})", payoutId, request.amount(),
                request.currency(), request.payeeName(), request.paymentIntentId());
        return instantSettlement
                ? ProviderResponse.success(payoutId, request.providerContactId(),
                        request.providerFundAccountId(), payoutId, "Simulated instant settlement")
                : ProviderResponse.processing(payoutId, request.providerContactId(),
                        request.providerFundAccountId(), payoutId, "Simulated payout queued");
    }

    @Override
    public ProviderResponse checkPayoutStatus(String providerPayoutId) {
        return ProviderResponse.success(providerPayoutId, null, null, providerPayoutId,
                "Simulated status check");
    }

    @Override
    public ProviderResponse initiateRefund(PaymentRefund refund, PaymentIntent intent) {
        String providerRef = "SIM-REV-" + UUID.randomUUID();
        return ProviderResponse.success(providerRef, null, null, providerRef, "Simulated refund");
    }

    @Override
    public PaymentProviderType getProviderType() {
        return PaymentProviderType.SIMULATED;
    }
}
