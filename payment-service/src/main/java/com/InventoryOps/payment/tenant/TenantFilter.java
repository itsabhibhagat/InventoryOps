package com.InventoryOps.payment.tenant;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Establishes {@link TenantContext} from gateway-injected trusted headers only (Section 4).
 *
 * <p>Webhook routes are excluded: provider callbacks arrive from outside the gateway and carry no
 * tenant headers. They are authenticated by HMAC signature instead, and resolve their organization
 * from the stored PaymentIntent that the provider payout id maps to — never from the callback body.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class TenantFilter extends OncePerRequestFilter {

    public static final String HEADER_ORG_ID = "X-Org-Id";
    public static final String HEADER_USER_ID = "X-User-Id";
    public static final String HEADER_REQUEST_ID = "X-Request-Id";
    public static final String HEADER_CORRELATION_ID = "X-Correlation-Id";
    public static final String HEADER_PERMISSIONS = "X-Permissions";

    private static final Set<String> UNTENANTED_PATHS = Set.of(
            "/actuator", "/healthz", "/readyz", "/webhooks",
            "/swagger-ui", "/v3/api-docs");

    private final UUID devDefaultOrgId;

    public TenantFilter(@Value("${app.tenant.dev-default-org-id:}") String devDefaultOrgId) {
        this.devDefaultOrgId = (devDefaultOrgId == null || devDefaultOrgId.isBlank())
                ? null : UUID.fromString(devDefaultOrgId.trim());
        if (this.devDefaultOrgId != null) {
            logger.warn("app.tenant.dev-default-org-id is set — requests without X-Org-Id will be "
                    + "attributed to " + this.devDefaultOrgId + ". LOCAL DEVELOPMENT ONLY.");
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return UNTENANTED_PATHS.stream().anyMatch(path::startsWith);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String requestId = firstNonBlank(request.getHeader(HEADER_REQUEST_ID), UUID.randomUUID().toString());
        String correlationId = firstNonBlank(request.getHeader(HEADER_CORRELATION_ID), requestId);

        try {
            UUID orgId = parseUuid(request.getHeader(HEADER_ORG_ID));
            UUID userId = parseUuid(request.getHeader(HEADER_USER_ID));

            if (orgId == null) {
                orgId = devDefaultOrgId;
            }
            if (userId == null && devDefaultOrgId != null) {
                userId = devDefaultOrgId;
            }

            if (orgId == null || userId == null) {
                writeError(response, requestId, "UNAUTHORIZED",
                        "Missing or invalid tenant identity headers from gateway");
                return;
            }

            Set<String> permissions = splitHeader(request.getHeader(HEADER_PERMISSIONS));
            TenantContext.set(TenantContext.of(orgId, userId, permissions, requestId, correlationId));

            MDC.put("organizationId", orgId.toString());
            MDC.put("userId", userId.toString());
            MDC.put("requestId", requestId);
            MDC.put("correlationId", correlationId);

            response.setHeader(HEADER_REQUEST_ID, requestId);
            response.setHeader(HEADER_CORRELATION_ID, correlationId);

            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            MDC.clear();
        }
    }

    /**
     * Hand-rolled JSON, deliberately NOT the autoconfigured {@code ObjectMapper} bean: this filter
     * runs during {@code onRefresh()} (embedded Tomcat bootstrap), before
     * {@code finishBeanFactoryInitialization()} — the autoconfigured ObjectMapper may not exist yet
     * at that point. Shape matches {@link com.InventoryOps.payment.exception.ErrorResponse}
     * (Section 33's common error shape) — this used to be a different, service-specific shape.
     */
    private void writeError(HttpServletResponse response, String requestId, String code, String message)
            throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":{\"code\":\"" + escape(code) + "\",\"message\":\""
                + escape(message) + "\",\"requestId\":\"" + escape(requestId) + "\"}}");
    }

    private static String escape(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String firstNonBlank(String a, String b) {
        return (a == null || a.isBlank()) ? b : a;
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Set<String> splitHeader(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(raw.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }
}
