package com.company.inventory_service.repository;

import com.company.inventory_service.domain.Stock;
import com.company.inventory_service.domain.StockId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StockRepository extends JpaRepository<Stock, StockId> {

    Page<Stock> findAllByOrganizationId(UUID organizationId, Pageable pageable);

    Optional<Stock> findByOrganizationIdAndId_ProductIdAndId_LocationId(
            UUID organizationId, UUID productId, UUID locationId);

    List<Stock> findAllByOrganizationIdAndId_ProductId(UUID organizationId, UUID productId);

    /** Pessimistic lock to serialize concurrent stock movements against the same product+location. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Stock s where s.organizationId = :organizationId "
            + "and s.id.productId = :productId and s.id.locationId = :locationId")
    Optional<Stock> lockForUpdate(@Param("organizationId") UUID organizationId,
                                   @Param("productId") UUID productId,
                                   @Param("locationId") UUID locationId);

    @Query("select s from Stock s where s.organizationId = :organizationId and s.quantityOnHand < s.reorderLevel")
    List<Stock> findBelowReorderLevel(@Param("organizationId") UUID organizationId);
}
