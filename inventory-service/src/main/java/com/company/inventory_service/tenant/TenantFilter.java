package com.company.inventory_service.tenant;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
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
 * Establishes {@link TenantContext} for every request from gateway-injected trusted headers only
 * (architecture doc Section 4). Never reads organization/user identity from body or query string.
 *
 * <p>Runs very early (right after the servlet container's own filters) so the rest of the chain,
 * including the entity-manager-per-request machinery, can rely on the context being present. Also
 * populates MDC so every structured log line carries organization/request/correlation ids (Section 23).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class TenantFilter extends OncePerRequestFilter {

    public static final String HEADER_ORG_ID = "X-Org-Id";
    public static final String HEADER_USER_ID = "X-User-Id";
    public static final String HEADER_REQUEST_ID = "X-Request-Id";
    public static final String HEADER_CORRELATION_ID = "X-Correlation-Id";
    public static final String HEADER_PERMISSIONS = "X-Permissions";
    public static final String HEADER_LOCATION_SCOPE = "X-Location-Scope";

    private static final Set<String> PUBLIC_PATHS = Set.of("/actuator", "/healthz", "/readyz");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return PUBLIC_PATHS.stream().anyMatch(path::startsWith);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String requestId = firstNonBlank(request.getHeader(HEADER_REQUEST_ID), UUID.randomUUID().toString());
        String correlationId = firstNonBlank(request.getHeader(HEADER_CORRELATION_ID), requestId);

        try {
            UUID orgId = parseUuid(request.getHeader(HEADER_ORG_ID));
            UUID userId = parseUuid(request.getHeader(HEADER_USER_ID));

            if (orgId == null || userId == null) {
                writeError(response, requestId,
                        "UNAUTHORIZED", "Missing or invalid tenant identity headers from gateway");
                return;
            }

            Set<String> permissions = splitHeader(request.getHeader(HEADER_PERMISSIONS));
            Set<UUID> locationScope = splitHeader(request.getHeader(HEADER_LOCATION_SCOPE)).stream()
                    .map(this::tryParseUuid)
                    .filter(java.util.Objects::nonNull)
                    .collect(Collectors.toSet());

            TenantContext.set(TenantContext.of(orgId, userId, permissions, locationScope, requestId, correlationId));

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
     * Hand-rolled JSON, deliberately NOT using the autoconfigured {@code ObjectMapper} bean: this
     * filter is instantiated during {@code onRefresh()} (embedded Tomcat bootstrap), which runs
     * BEFORE {@code finishBeanFactoryInitialization()} — the autoconfigured ObjectMapper may not
     * exist yet at that point, so injecting it here is a startup-order trap. The shape matches
     * {@link com.company.inventory_service.exception.ApiError} (Section 33's common error shape).
     */
    private void writeError(HttpServletResponse response, String requestId, String code, String message)
            throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        String json = "{\"error\":{\"code\":\"" + escape(code) + "\",\"message\":\"" + escape(message)
                + "\",\"requestId\":\"" + escape(requestId) + "\"}}";
        response.getWriter().write(json);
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

    private UUID tryParseUuid(String raw) {
        return parseUuid(raw);
    }

    private static Set<String> splitHeader(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }
}
