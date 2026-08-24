package com.InventoryOps.authservice.security;

import com.InventoryOps.authservice.entity.AppUser;
import com.InventoryOps.authservice.entity.Permission;
import com.InventoryOps.authservice.entity.Role;
import com.InventoryOps.authservice.repository.AppUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Resolves a user's roles/permissions inside an active transaction, so the LAZY {@code
 * user.roles}/{@code role.permissions} collections are fully materialized before the Hibernate
 * session closes. {@link AuthenticationFilter} runs outside Spring MVC's request-handling scope
 * (a servlet {@code Filter}, not a controller), so a plain repository call there returns a
 * detached entity — touching a lazy collection afterward throws
 * {@code LazyInitializationException}, which also bypasses {@code GlobalExceptionHandler} entirely
 * (it isn't a controller-thrown exception), surfacing as an opaque default-whitelabel 500 instead
 * of a proper 401/error shape. This class is the fix: do the fetch AND the collection access in one
 * transactional method, and hand the filter back plain, already-resolved data.
 */
@Component
@RequiredArgsConstructor
public class PrincipalResolver {

    private final AppUserRepository appUserRepository;

    public record ResolvedUser(AppUser user, Set<String> roleNames, Set<String> permissionCodes) {
    }

    @Transactional(readOnly = true)
    public Optional<ResolvedUser> resolve(UUID userId) {
        return appUserRepository.findById(userId).map(user -> {
            Set<String> roleNames = user.getRoles().stream().map(Role::getName).collect(Collectors.toSet());
            Set<String> permissionCodes = user.getRoles().stream()
                    .flatMap(r -> r.getPermissions().stream())
                    .map(Permission::getCode)
                    .collect(Collectors.toSet());
            return new ResolvedUser(user, roleNames, permissionCodes);
        });
    }
}
