package com.InventoryOps.payment.repository;

import com.InventoryOps.payment.entity.IdempotencyRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, Long> {
    Optional<IdempotencyRecord> findByOrganizationIdAndIdempotencyKey(UUID organizationId, String idempotencyKey);
    void deleteByExpiresAtBefore(LocalDateTime now);
}
