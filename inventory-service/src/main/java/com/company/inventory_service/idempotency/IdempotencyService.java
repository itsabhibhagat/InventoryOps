package com.company.inventory_service.idempotency;

import com.company.inventory_service.domain.IdempotencyKeyRecord;
import com.company.inventory_service.exception.Exceptions;
import com.company.inventory_service.repository.IdempotencyKeyRepository;
import com.company.inventory_service.tenant.TenantContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Backs the {@code Idempotency-Key} header contract required on the mutating inventory endpoints
 * (architecture doc Section 33: stock-in/out/transfer/adjustment/wastage). A replay with the same
 * key + identical payload returns the original response; the same key with a different payload is
 * rejected with 409 {@code IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_PAYLOAD}.
 *
 * <p>{@link #execute} runs in the SAME transaction as the wrapped business action, so the
 * idempotency record and the business write (stock, transaction, outbox) commit atomically. Two
 * genuinely concurrent requests with the same key that both miss the initial lookup will race on
 * the unique (organization_id, endpoint, idempotency_key) constraint at commit time; the loser's
 * entire transaction rolls back and the client is expected to retry, at which point it will observe
 * and replay the winner's now-committed response.
 */
@Service
public class IdempotencyService {

    private final IdempotencyKeyRepository repository;
    private final ObjectMapper objectMapper;
    private final long ttlHours;

    public IdempotencyService(IdempotencyKeyRepository repository, ObjectMapper objectMapper,
                               @Value("${app.idempotency.ttl-hours:24}") long ttlHours) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.ttlHours = ttlHours;
    }

    @Transactional
    public <T> IdempotentResult<T> execute(String endpoint, String idempotencyKey, Object requestPayload,
                                            Class<T> responseType, Supplier<T> action) {
        var organizationId = TenantContext.getOrganizationId();
        String requestHash = sha256(toJson(requestPayload));

        Optional<IdempotencyKeyRecord> existing =
                repository.findByOrganizationIdAndEndpointAndIdempotencyKey(organizationId, endpoint, idempotencyKey);

        if (existing.isPresent()) {
            IdempotencyKeyRecord record = existing.get();
            if (!record.getRequestHash().equals(requestHash)) {
                throw Exceptions.idempotencyKeyReused();
            }
            return new IdempotentResult<>(fromJson(record.getResponseBody(), responseType), true);
        }

        T result = action.get();

        IdempotencyKeyRecord record = new IdempotencyKeyRecord();
        record.setOrganizationId(organizationId);
        record.setEndpoint(endpoint);
        record.setIdempotencyKey(idempotencyKey);
        record.setRequestHash(requestHash);
        record.setResponseStatus(201);
        record.setResponseBody(toJson(result));
        record.setExpiresAt(Instant.now().plus(ttlHours, ChronoUnit.HOURS));
        try {
            repository.saveAndFlush(record);
        } catch (DataIntegrityViolationException e) {
            throw Exceptions.idempotencyKeyReused();
        }

        return new IdempotentResult<>(result, false);
    }

    public record IdempotentResult<T>(T body, boolean replayed) {
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize idempotency payload", e);
        }
    }

    private <T> T fromJson(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to deserialize stored idempotent response", e);
        }
    }

    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
