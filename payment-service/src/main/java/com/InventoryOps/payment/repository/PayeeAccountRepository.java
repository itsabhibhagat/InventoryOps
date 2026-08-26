package com.InventoryOps.payment.repository;

import com.InventoryOps.payment.entity.PayeeAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface PayeeAccountRepository extends JpaRepository<PayeeAccount, Long> {

    Optional<PayeeAccount> findByOrganizationIdAndProviderTypeAndPayeeEmployeeIdAndAccountNumberAndIfsc(
            UUID organizationId, String providerType, String payeeEmployeeId, String accountNumber, String ifsc);
}
