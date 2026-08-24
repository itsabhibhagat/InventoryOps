package com.InventoryOps.authservice.entity;

import com.InventoryOps.authservice.enums.ServiceStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/**
 * Architecture doc Section 5. Lives inside Auth's own schema/DB, not a separate microservice — see
 * Section 5's rationale (tiny, low-write-volume, Auth is already the first hop on every request).
 */
@Entity
@Table(name = "organization_service_config")
@Getter
@Setter
@NoArgsConstructor
public class OrganizationServiceConfig {

    @EmbeddedId
    private Id id;

    @Enumerated(EnumType.STRING)
    private ServiceStatus status;

    private Instant enabledAt;
    private Instant disabledAt;
    private int version;
    private UUID updatedBy;

    public OrganizationServiceConfig(UUID organizationId, String serviceName, ServiceStatus status,
                                      Instant enabledAt, int version) {
        this.id = new Id(organizationId, serviceName);
        this.status = status;
        this.enabledAt = enabledAt;
        this.version = version;
    }

    @Embeddable
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Id implements Serializable {
        private UUID organizationId;
        private String serviceName;
    }
}
