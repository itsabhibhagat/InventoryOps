package com.InventoryOps.payment.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Centralizes the {@code Authorization: Bearer <app.internal-service-token>} check for every
 * {@code /internal/v1/payments/**} route (Section 8/24), the same way {@link
 * com.InventoryOps.payment.tenant.TenantFilter} centralizes tenant-header handling and {@link
 * PermissionAspect} centralizes permission checks — one enforcement point, not one per controller
 * method. The per-method version of this check ({@code InternalPaymentController}, before this
 * filter existed) worked today only because every existing method happened to call it; a new
 * endpoint added later without remembering to call it would have been silently unauthenticated,
 * reproducing the exact vulnerability this check exists to close.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 5)
public class InternalServiceAuthFilter extends OncePerRequestFilter {

    private final String internalServiceToken;

    public InternalServiceAuthFilter(@Value("${app.internal-service-token}") String internalServiceToken) {
        this.internalServiceToken = internalServiceToken;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/internal/v1/payments");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String expected = "Bearer " + internalServiceToken;
        String authorization = request.getHeader("Authorization");
        if (internalServiceToken == null || internalServiceToken.isBlank() || !expected.equals(authorization)) {
            String requestId = firstNonBlank(request.getHeader("X-Request-Id"), UUID.randomUUID().toString());
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":{\"code\":\"UNAUTHORIZED\",\"message\":\""
                    + "Invalid internal service credential\",\"requestId\":\"" + requestId + "\"}}");
            return;
        }
        chain.doFilter(request, response);
    }

    private static String firstNonBlank(String a, String b) {
        return (a == null || a.isBlank()) ? b : a;
    }
}
