package com.InventoryOps.payment.service.provider;

public record ProviderResponse(
        boolean success,
        String providerReference,
        String contactId,
        String fundAccountId,
        String payoutId,
        String status,
        String failureReason,
        String rawResponse
) {
    public static ProviderResponse success(String providerRef, String contactId, String fundAccountId,
                                           String payoutId, String rawResponse) {
        return new ProviderResponse(true, providerRef, contactId, fundAccountId, payoutId,
                "COMPLETED", null, rawResponse);
    }

    public static ProviderResponse failed(String failureReason) {
        return new ProviderResponse(false, null, null, null, null, "FAILED", failureReason, null);
    }

    public static ProviderResponse processing(String providerRef, String contactId, String fundAccountId,
                                              String payoutId, String rawResponse) {
        return new ProviderResponse(true, providerRef, contactId, fundAccountId, payoutId,
                "PROCESSING", null, rawResponse);
    }

    /** Money left, then came back — the receiving bank rejected or returned the credit. */
    public static ProviderResponse reversed(String payoutId, String rawResponse) {
        return new ProviderResponse(true, payoutId, null, null, payoutId,
                "REVERSED", "Payout reversed by bank", rawResponse);
    }
}
