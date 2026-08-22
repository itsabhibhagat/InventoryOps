package com.company.inventory_service.repository;

import com.company.inventory_service.domain.Wastage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public interface WastageRepository extends JpaRepository<Wastage, UUID> {

    Page<Wastage> findAllByOrganizationIdOrderByCreatedAtDesc(UUID organizationId, Pageable pageable);

    @org.springframework.data.jpa.repository.Query(
            "select coalesce(sum(w.qty), 0) from Wastage w where w.organizationId = :organizationId "
                    + "and w.locationId = :locationId and w.createdAt >= :since")
    BigDecimal sumQtySince(UUID organizationId, UUID locationId, Instant since);
}
