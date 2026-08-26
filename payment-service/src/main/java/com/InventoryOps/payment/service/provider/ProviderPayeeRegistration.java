package com.InventoryOps.payment.service.provider;

/** Provider-side identifiers for a registered payee bank account (contact + fund account). */
public record ProviderPayeeRegistration(String contactId, String fundAccountId) {
}
