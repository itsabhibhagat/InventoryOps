package com.company.inventory_service.repository;

import com.company.inventory_service.domain.IdempotencyKeyRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKeyRecord, UUID> {
    Optional<IdempotencyKeyRecord> findByOrganizationIdAndEndpointAndIdempotencyKey(
            UUID organizationId, String endpoint, String idempotencyKey);

    void deleteAllByExpiresAtBefore(Instant cutoff);
}
