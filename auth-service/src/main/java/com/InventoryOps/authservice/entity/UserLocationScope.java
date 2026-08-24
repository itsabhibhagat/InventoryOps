package com.InventoryOps.authservice.entity;

import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.UUID;

/**
 * Restricts which locations a role applies to for a given user (Section 9's "Rahul = Inventory
 * Manager scoped to Warehouse A only" example). {@code locationId} is not a local FK — Location is
 * owned by Inventory Service (Section 32: cross-schema references are logical only, no DB FK).
 */
@Entity
@Table(name = "user_location_scope")
@Getter
@NoArgsConstructor
public class UserLocationScope {

    @EmbeddedId
    private Id id;

    public UserLocationScope(UUID userId, UUID locationId) {
        this.id = new Id(userId, locationId);
    }

    @Embeddable
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Id implements Serializable {
        private UUID userId;
        private UUID locationId;
    }
}
