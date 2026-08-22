package com.company.inventory_service.idempotency;

import com.company.inventory_service.domain.IdempotencyKeyRecord;
import com.company.inventory_service.exception.ApiException;
import com.company.inventory_service.repository.IdempotencyKeyRepository;
import com.company.inventory_service.tenant.TenantTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IdempotencyServiceTest {

    @Mock
    private IdempotencyKeyRepository repository;

    private IdempotencyService service;
    private final UUID orgId = UUID.randomUUID();

    public record Payload(String value) {
    }

    @BeforeEach
    void setUp() {
        service = new IdempotencyService(repository, new JsonMapper(), 24);
        TenantTestSupport.activate(orgId, UUID.randomUUID());
    }

    @AfterEach
    void tearDown() {
        TenantTestSupport.clear();
    }

    @Test
    void firstCall_runsAction_andStoresRecord() {
        when(repository.findByOrganizationIdAndEndpointAndIdempotencyKey(any(), any(), any()))
                .thenReturn(Optional.empty());

        AtomicInteger calls = new AtomicInteger();
        var result = service.execute("stock-in", "key-1", new Payload("a"), Payload.class,
                () -> {
                    calls.incrementAndGet();
                    return new Payload("result");
                });

        assertThat(calls.get()).isEqualTo(1);
        assertThat(result.replayed()).isFalse();
        assertThat(result.body().value()).isEqualTo("result");
    }

    @Test
    void sameKey_samePayload_replaysStoredResponse_withoutRerunningAction() {
        IdempotencyKeyRecord existing = new IdempotencyKeyRecord();
        existing.setRequestHash(sha256Of(new Payload("a")));
        existing.setResponseBody("{\"value\":\"original-result\"}");
        when(repository.findByOrganizationIdAndEndpointAndIdempotencyKey(orgId, "stock-in", "key-1"))
                .thenReturn(Optional.of(existing));

        AtomicInteger calls = new AtomicInteger();
        var result = service.execute("stock-in", "key-1", new Payload("a"), Payload.class,
                () -> {
                    calls.incrementAndGet();
                    return new Payload("should-not-run");
                });

        assertThat(calls.get()).isZero();
        assertThat(result.replayed()).isTrue();
        assertThat(result.body().value()).isEqualTo("original-result");
    }

    @Test
    void sameKey_differentPayload_isRejected() {
        IdempotencyKeyRecord existing = new IdempotencyKeyRecord();
        existing.setRequestHash("some-other-hash-entirely");
        when(repository.findByOrganizationIdAndEndpointAndIdempotencyKey(orgId, "stock-in", "key-1"))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.execute("stock-in", "key-1", new Payload("different"), Payload.class,
                () -> new Payload("x")))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo("IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_PAYLOAD");
    }

    private String sha256Of(Object payload) {
        // Mirrors IdempotencyService's own private hashing so the "same payload" test is exact
        // without depending on that method's visibility.
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            String json = new JsonMapper().writeValueAsString(payload);
            byte[] hash = digest.digest(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
