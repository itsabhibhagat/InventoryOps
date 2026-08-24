package com.InventoryOps.authservice.security;

import java.util.Set;
import java.util.UUID;

/** Populated by {@link AuthenticationFilter} for every authenticated request, cleared after. */
public final class CurrentUserContext {

    private static final ThreadLocal<CurrentUser> CURRENT = new ThreadLocal<>();

    private CurrentUserContext() {
    }

    public static void set(CurrentUser user) {
        CURRENT.set(user);
    }

    public static CurrentUser get() {
        CurrentUser user = CURRENT.get();
        if (user == null) {
            throw new IllegalStateException("No authenticated user in context");
        }
        return user;
    }

    public static void clear() {
        CURRENT.remove();
    }

    public record CurrentUser(UUID userId, UUID organizationId, String email, Set<String> roles, Set<String> permissions) {
        public boolean hasPermission(String code) {
            return permissions.contains(code);
        }
    }
}
