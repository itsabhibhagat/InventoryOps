package com.InventoryOps.payment.service;

import com.InventoryOps.payment.entity.PayeeAccount;
import com.InventoryOps.payment.repository.PayeeAccountRepository;
import com.InventoryOps.payment.service.provider.ProviderPayeeRegistration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Transactional persistence for {@link PayeeAccount}, kept in its own bean so that
 * {@link PayeeAccountService} can call the provider over the network with no transaction open.
 * (Self-invoked {@code @Transactional} methods are not proxied by Spring, so splitting the bean is
 * what actually makes the boundary real rather than decorative.)
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PayeeAccountStore {

    private final PayeeAccountRepository repository;

    @Transactional(readOnly = true)
    public Optional<PayeeAccount> find(UUID orgId, String providerType, String employeeKey,
                                       String account, String ifsc) {
        return repository.findByOrganizationIdAndProviderTypeAndPayeeEmployeeIdAndAccountNumberAndIfsc(
                orgId, providerType, employeeKey, account, ifsc);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void save(UUID orgId, String providerType, String employeeKey, String account, String ifsc,
                     String payeeName, ProviderPayeeRegistration registration) {
        try {
            repository.save(PayeeAccount.builder()
                    .organizationId(orgId)
                    .providerType(providerType)
                    .payeeEmployeeId(employeeKey)
                    .accountNumber(account)
                    .ifsc(ifsc)
                    .payeeName(payeeName)
                    .providerContactId(registration.contactId())
                    .providerFundAccountId(registration.fundAccountId())
                    .lastUsedAt(LocalDateTime.now())
                    .build());
        } catch (DataIntegrityViolationException e) {
            // Two payouts for the same employee registered concurrently; keeping the first is fine.
            log.debug("Payee account for {} already registered concurrently", employeeKey);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void touch(Long payeeAccountId) {
        repository.findById(payeeAccountId).ifPresent(account -> {
            account.setLastUsedAt(LocalDateTime.now());
            repository.save(account);
        });
    }
}
