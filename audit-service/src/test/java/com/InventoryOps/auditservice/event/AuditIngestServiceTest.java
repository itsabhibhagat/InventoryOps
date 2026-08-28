package com.InventoryOps.auditservice.event;

import com.InventoryOps.auditservice.entity.AuditEvent;
import com.InventoryOps.auditservice.repository.AuditEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuditIngestServiceTest {

    @Mock
    private AuditEventRepository repository;

    private AuditIngestService service;

    @BeforeEach
    void setUp() {
        service = new AuditIngestService(repository, new ObjectMapper().findAndRegisterModules());
    }

    @Test
    void ingest_duplicateEventId_isSkipped() {
        UUID eventId = UUID.randomUUID();
        when(repository.existsByEventId(eventId)).thenReturn(true);

        service.ingest(envelope(eventId, "EmployeeCreated", Map.of("name", "Rahul")));

        verify(repository, never()).save(any());
    }

    @Test
    void ingest_genericDomainEvent_infersResourceTypeAndStoresPayloadAsAfter() {
        UUID eventId = UUID.randomUUID();
        when(repository.existsByEventId(eventId)).thenReturn(false);

        service.ingest(envelope(eventId, "EmployeeCreated", Map.of("name", "Rahul Sharma")));

        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(repository).save(captor.capture());
        AuditEvent saved = captor.getValue();

        assertThat(saved.getAction()).isEqualTo("EmployeeCreated");
        assertThat(saved.getResourceType()).isEqualTo("Employee");
        assertThat(saved.getBeforeState()).isNull();
        assertThat(saved.getAfterState()).contains("Rahul Sharma");
        assertThat(saved.getResult()).isEqualTo("SUCCESS");
    }

    @Test
    void ingest_auditedEnvelope_usesExplicitFields() {
        UUID eventId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        when(repository.existsByEventId(eventId)).thenReturn(false);

        Map<String, Object> payload = Map.of(
                "action", "ServiceDisabled",
                "resourceType", "OrganizationServiceConfig",
                "resourceId", "PAYROLL",
                "actorUserId", actorId.toString(),
                "before", Map.of("status", "ENABLED"),
                "after", Map.of("status", "DISABLED")
        );

        service.ingest(envelope(eventId, "Audited", payload));

        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(repository).save(captor.capture());
        AuditEvent saved = captor.getValue();

        assertThat(saved.getAction()).isEqualTo("ServiceDisabled");
        assertThat(saved.getResourceType()).isEqualTo("OrganizationServiceConfig");
        assertThat(saved.getResourceId()).isEqualTo("PAYROLL");
        assertThat(saved.getUserId()).isEqualTo(actorId);
        assertThat(saved.getBeforeState()).contains("ENABLED");
        assertThat(saved.getAfterState()).contains("DISABLED");
    }

    @Test
    void ingest_missingOrganizationId_isSkipped() {
        EventEnvelope withoutOrg = new EventEnvelope(UUID.randomUUID(), "EmployeeCreated", 1, null,
                "employee-service", Instant.now(), null, "e-1", Map.of());

        service.ingest(withoutOrg);

        verify(repository, never()).save(any());
    }

    @Test
    void ingest_auditedEnvelopeWithNullPayload_doesNotThrow_fallsBackToGeneric() {
        UUID eventId = UUID.randomUUID();
        when(repository.existsByEventId(eventId)).thenReturn(false);

        // A malformed "Audited" event with no payload at all — must not NPE (payload.actorUserId()
        // on a null convertValue() result), and must still produce a row via the generic fallback.
        EventEnvelope malformed = new EventEnvelope(eventId, "Audited", 1, UUID.randomUUID(),
                "auth-service", Instant.now(), UUID.randomUUID(), "org-1", null);

        service.ingest(malformed);

        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getAction()).isEqualTo("Audited");
    }

    private EventEnvelope envelope(UUID eventId, String eventType, Map<String, Object> payload) {
        return new EventEnvelope(eventId, eventType, 1, UUID.randomUUID(), "employee-service",
                Instant.now(), UUID.randomUUID(), "e-1", payload);
    }
}
