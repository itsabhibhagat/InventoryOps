package com.InventoryOps.payment.service;

import com.InventoryOps.payment.entity.PayeeAccount;
import com.InventoryOps.payment.entity.PaymentIntent;
import com.InventoryOps.payment.service.provider.PaymentProviderAdapter;
import com.InventoryOps.payment.service.provider.ProviderPayeeRegistration;
import com.InventoryOps.payment.service.provider.ProviderPayoutRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Resolves the provider-side payee identifiers for an employee's bank account, registering them the
 * first time and reusing them on every payout after that.
 *
 * <p>Keyed on (org, employee, account number, IFSC) rather than employee alone: when an employee
 * changes bank, the new account registers as a new payee instead of quietly paying the old one.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PayeeAccountService {

    private final PayeeAccountStore store;
    private final BankAccountValidator validator;

    public ProviderPayeeRegistration resolve(PaymentIntent intent, PaymentProviderAdapter adapter) {
        UUID orgId = intent.getOrganizationId();
        String providerType = adapter.getProviderType().name();
        String employeeKey = intent.getPayeeEmployeeId() != null
                ? intent.getPayeeEmployeeId() : intent.getReferenceId();
        String account = validator.normaliseAccount(intent.getPayeeBankAccount());
        String ifsc = validator.normaliseIfsc(intent.getPayeeIfsc());

        PayeeAccount cached = store.find(orgId, providerType, employeeKey, account, ifsc).orElse(null);
        if (cached != null && cached.getProviderFundAccountId() != null) {
            store.touch(cached.getId());
            return new ProviderPayeeRegistration(cached.getProviderContactId(), cached.getProviderFundAccountId());
        }

        ProviderPayeeRegistration registration = adapter.registerPayee(ProviderPayoutRequest.from(intent));
        store.save(orgId, providerType, employeeKey, account, ifsc, intent.getPayeeName(), registration);
        log.info("Registered payee {} ({}) with {} as fund account {}",
                employeeKey, validator.mask(account), providerType, registration.fundAccountId());
        return registration;
    }
}
