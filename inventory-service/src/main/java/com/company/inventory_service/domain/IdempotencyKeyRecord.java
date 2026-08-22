package com.company.inventory_service.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * Backs the {@code Idempotency-Key} header contract (architecture doc Section 33): a mutating
 * request replayed with the same key + payload returns the original response; the same key with a
 * different payload is rejected with {@code IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_PAYLOAD}.
 */
@Entity
@Table(name = "idempotency_key")
@Getter
@Setter
@NoArgsConstructor
public class IdempotencyKeyRecord extends BaseEntity {

    private String endpoint;

    @Column(name = "idempotency_key")
    private String idempotencyKey;

    private String requestHash;
    private Integer responseStatus;

    @JdbcTypeCode(SqlTypes.JSON)
    private String responseBody;

    private Instant expiresAt;
}
