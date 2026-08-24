package com.InventoryOps.authservice.entity;

import com.InventoryOps.authservice.enums.UserStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Table is {@code app_user} — "user" is a reserved word in Postgres. Never stores anything HR-shaped
 * (that's Employee Service's job, Section 8/12) — only identity/credential data.
 */
@Entity
@Table(name = "app_user")
@Getter
@Setter
@NoArgsConstructor
public class AppUser {

    @Id
    private UUID id;

    private UUID organizationId;
    private String email;
    private String passwordHash;

    private boolean mfaEnabled;
    private String mfaSecretEncrypted;

    @Enumerated(EnumType.STRING)
    private UserStatus status;

    /** Bumped on password change / "log out everywhere" — see JwtService. */
    private int tokenVersion;

    private Instant createdAt;
    private Instant updatedAt;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "user_role",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id"))
    private Set<Role> roles = new HashSet<>();
}
