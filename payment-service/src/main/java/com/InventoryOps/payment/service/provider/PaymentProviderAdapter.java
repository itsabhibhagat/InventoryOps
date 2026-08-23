package com.InventoryOps.payment.service.provider;

import com.InventoryOps.payment.entity.PaymentIntent;
import com.InventoryOps.payment.entity.PaymentRefund;
import com.InventoryOps.payment.enums.PaymentProviderType;

public interface PaymentProviderAdapter {

    /**
     * Registers a payee bank account with the provider. Called once per (employee, bank account)
     * and cached — not on every payout.
     */
    ProviderPayeeRegistration registerPayee(ProviderPayoutRequest request);

    /** Sends the money. Expects an already-registered payee on {@code request}. */
    ProviderResponse initiatePayout(ProviderPayoutRequest request);

    /** Source of truth when a webhook never arrived, or arrived and was lost. */
    ProviderResponse checkPayoutStatus(String providerPayoutId);

    ProviderResponse initiateRefund(PaymentRefund refund, PaymentIntent intent);

    PaymentProviderType getProviderType();
}
