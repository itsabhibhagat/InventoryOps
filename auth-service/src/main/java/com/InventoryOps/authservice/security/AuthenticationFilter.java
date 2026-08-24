package com.InventoryOps.authservice.security;

import com.InventoryOps.authservice.enums.UserStatus;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Validates the {@code Authorization: Bearer <jwt>} header on user-facing endpoints ({@code
 * /api/v1/me/**}, {@code /api/v1/admin/**}) and populates {@link CurrentUserContext}.
 *
 * <p>Deliberately re-reads the user (status, token_version, roles→permissions) from the DB on every
 * request rather than trusting only the JWT's embedded claims: this is what makes token_version
 * bumps (password change / "log out everywhere", Section 8) and role/permission changes take effect
 * immediately, without waiting for token expiry. It also matches Section 39's explicit anti-pattern
 * ("Storing every field in JWT") — permissions are fetched fresh, not baked into the token.
 *
 * <p>The actual DB read + roles/permissions resolution is delegated to {@link PrincipalResolver}
 * rather than done inline here: this filter runs outside Spring MVC's request-handling scope (a
 * servlet {@code Filter}, not a controller), so touching a LAZY collection on an entity fetched here
 * directly would throw {@code LazyInitializationException} after the fetch's own transaction closes
 * — and that exception would bypass {@code GlobalExceptionHandler} entirely, surfacing as an opaque
 * default-whitelabel 500 instead of a clean 401. {@code PrincipalResolver} does the fetch AND the
 * collection access inside one transaction and hands back plain, already-resolved data.
 *
 * <p>{@code /internal/v1/**} routes are exempt here — they authenticate via a separate
 * service-credential bearer token, not a user JWT (see {@code InternalOrganizationController}).
 */
@Component
@RequiredArgsConstructor
public class AuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final PrincipalResolver principalResolver;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/api/v1/auth/") || path.startsWith("/internal/")
                || path.startsWith("/actuator") || path.startsWith("/swagger-ui")
                || path.startsWith("/v3/api-docs") || path.equals("/healthz") || path.equals("/readyz")
                || path.startsWith("/.well-known/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            String header = request.getHeader("Authorization");
            if (header == null || !header.startsWith("Bearer ")) {
                writeUnauthorized(response, "Missing or malformed Authorization header");
                return;
            }

            Claims claims;
            try {
                claims = jwtService.parseAndValidate(header.substring("Bearer ".length()));
            } catch (Exception e) {
                writeUnauthorized(response, "Invalid or expired access token");
                return;
            }

            UUID userId = UUID.fromString(claims.getSubject());
            int tokenVersionInJwt = claims.get("tv", Integer.class);

            var resolved = principalResolver.resolve(userId).orElse(null);
            if (resolved == null || resolved.user().getStatus() != UserStatus.ACTIVE
                    || resolved.user().getTokenVersion() != tokenVersionInJwt) {
                writeUnauthorized(response, "Token no longer valid");
                return;
            }

            CurrentUserContext.set(new CurrentUserContext.CurrentUser(
                    resolved.user().getId(), resolved.user().getOrganizationId(), resolved.user().getEmail(),
                    resolved.roleNames(), resolved.permissionCodes()));

            chain.doFilter(request, response);
        } finally {
            CurrentUserContext.clear();
        }
    }

    private void writeUnauthorized(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.getWriter().write(
                "{\"error\":{\"code\":\"UNAUTHORIZED\",\"message\":\"" + message.replace("\"", "'") + "\"}}");
    }
}
