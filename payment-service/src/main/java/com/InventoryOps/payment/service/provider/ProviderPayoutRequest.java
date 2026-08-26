package com.InventoryOps.payment.service.provider;

import com.InventoryOps.payment.entity.PaymentIntent;
import com.InventoryOps.payment.enums.PaymentMode;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Everything a provider adapter needs to move money, with the payee already registered.
 *
 * <p>{@code providerFundAccountId} is resolved once per employee bank account and cached, so the
 * payout itself is a single provider call rather than contact + fund account + payout on every
 * salary. {@code idempotencyKey} is passed through to the provider so a retried request cannot
 * become a second transfer at the bank — our own database key protects our records; only the
 * provider's key protects the money.
 */
public record ProviderPayoutRequest(
        String paymentIntentId,
        UUID organizationId,
        String payeeName,
        String payeeBankAccount,
        String payeeBankName,
        String payeeIfsc,
        String payeeEmployeeId,
        String providerContactId,
        String providerFundAccountId,
        BigDecimal amount,
        String currency,
        PaymentMode paymentMode,
        String referenceId,
        String idempotencyKey,
        String narration
) {
    public static ProviderPayoutRequest from(PaymentIntent pi) {
        return from(pi, pi.getProviderContactId(), pi.getProviderFundAccountId());
    }

    public static ProviderPayoutRequest from(PaymentIntent pi, String contactId, String fundAccountId) {
        return new ProviderPayoutRequest(
                pi.getPaymentIntentId(),
                pi.getOrganizationId(),
                pi.getPayeeName(),
                pi.getPayeeBankAccount(),
                pi.getPayeeBankName(),
                pi.getPayeeIfsc(),
                pi.getPayeeEmployeeId(),
                contactId,
                fundAccountId,
                pi.getAmount(),
                pi.getCurrency(),
                pi.getPaymentMode(),
                pi.getReferenceId(),
                // The payment intent id is already unique per payout and stable across retries,
                // which makes it the natural provider-side idempotency key.
                pi.getPaymentIntentId(),
                "Salary " + pi.getReferenceId());
    }
}
