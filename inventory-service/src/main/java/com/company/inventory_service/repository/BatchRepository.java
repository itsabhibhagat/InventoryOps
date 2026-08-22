package com.company.inventory_service.repository;

import com.company.inventory_service.domain.Batch;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BatchRepository extends JpaRepository<Batch, UUID> {
    List<Batch> findAllByOrganizationIdAndProductId(UUID organizationId, UUID productId);
    Optional<Batch> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * FEFO (first-expiry-first-out) candidates for consumption: batches with quantity left,
     * soonest expiry first (nulls — i.e. non-expiry-tracked batches — last). Locked for update so
     * two concurrent stock-outs against the same product can't both allocate from the same units.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Batch b where b.organizationId = :organizationId and b.productId = :productId "
            + "and b.remainingQty > 0 order by b.expiryDate asc nulls last")
    List<Batch> findConsumableFefo(@Param("organizationId") UUID organizationId, @Param("productId") UUID productId);
}
