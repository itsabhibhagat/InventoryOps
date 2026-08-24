package com.InventoryOps.apigateway.filter;

import com.InventoryOps.apigateway.client.AuthContextClient;
import com.InventoryOps.apigateway.config.GatewayProperties;
import com.InventoryOps.apigateway.exception.GatewayApiException;
import org.slf4j.MDC;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.UUID;

/**
 * The gateway's core value-add over every downstream service calling each other directly
 * (architecture doc Section 10/11): for every non-public route, resolves the caller's identity via
 * {@link AuthContextClient} and injects {@code X-Org-Id}/{@code X-User-Id}/{@code X-Permissions}/
 * {@code X-Roles} — the exact headers inventory-service's {@code TenantFilter} already documents
 * itself as trusting "from gateway-injected trusted headers only". Before this service existed,
 * nothing actually set those headers but a caller willing to fabricate them by hand; this filter is
 * what makes that trust assumption true.
 *
 * <p>Always strips any client-supplied copies of those same headers first, on every route (public or
 * not) — otherwise a caller could set {@code X-Org-Id} themselves on a request that skips identity
 * resolution (e.g. one hitting a public path) and have it pass through unexamined.
 *
 * <p>Runs before {@code NettyRoutingFilter} (default order {@code Integer.MAX_VALUE}) so the
 * downstream call always sees the resolved/stripped headers, never the raw client-supplied ones.
 */
@Component
public class AuthContextGlobalFilter implements GlobalFilter, Ordered {

    private static final List<String> SPOOFABLE_HEADERS =
            List.of("X-Org-Id", "X-User-Id", "X-Permissions", "X-Roles", "X-Location-Scope");

    private final GatewayProperties gatewayProperties;
    private final AuthContextClient authContextClient;

    public AuthContextGlobalFilter(GatewayProperties gatewayProperties, AuthContextClient authContextClient) {
        this.gatewayProperties = gatewayProperties;
        this.authContextClient = authContextClient;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 100;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest originalRequest = exchange.getRequest();
        String path = originalRequest.getPath().value();

        String requestId = firstNonBlank(originalRequest.getHeaders().getFirst("X-Request-Id"), UUID.randomUUID().toString());
        String correlationId = firstNonBlank(originalRequest.getHeaders().getFirst("X-Correlation-Id"), requestId);
        exchange.getResponse().getHeaders().set("X-Request-Id", requestId);
        exchange.getResponse().getHeaders().set("X-Correlation-Id", correlationId);
        MDC.put("requestId", requestId);
        MDC.put("correlationId", correlationId);

        // ServerHttpRequest.Builder has no bulk "remove" — strip each spoofable header explicitly
        // so a caller can never smuggle a fake X-Org-Id/X-User-Id/etc. through the gateway.
        ServerHttpRequest.Builder builder = originalRequest.mutate();
        for (String header : SPOOFABLE_HEADERS) {
            builder.headers(httpHeaders -> httpHeaders.remove(header));
        }
        builder.header("X-Request-Id", requestId);
        builder.header("X-Correlation-Id", correlationId);

        if (gatewayProperties.isPublic(path)) {
            ServerWebExchange mutated = exchange.mutate().request(builder.build()).build();
            return chain.filter(mutated).doFinally(s -> MDC.clear());
        }

        String authorization = originalRequest.getHeaders().getFirst("Authorization");
        if (authorization == null || authorization.isBlank() || !authorization.startsWith("Bearer ")) {
            MDC.clear();
            return Mono.error(new GatewayApiException(
                    HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Missing or malformed Authorization header"));
        }

        return authContextClient.resolve(authorization, requestId)
                .flatMap(ctx -> {
                    builder.header("X-Org-Id", ctx.organizationId());
                    builder.header("X-User-Id", ctx.userId());
                    builder.header("X-Permissions", String.join(",", ctx.permissions()));
                    builder.header("X-Roles", String.join(",", ctx.roles()));
                    ServerWebExchange mutated = exchange.mutate().request(builder.build()).build();
                    return chain.filter(mutated);
                })
                .doFinally(s -> MDC.clear());
    }

    private static String firstNonBlank(String a, String b) {
        return (a == null || a.isBlank()) ? b : a;
    }
}
