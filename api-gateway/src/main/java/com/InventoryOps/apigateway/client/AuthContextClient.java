package com.InventoryOps.apigateway.client;

import com.InventoryOps.apigateway.exception.GatewayApiException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * Resolves the caller's identity/permissions from the forwarded {@code Authorization} bearer token
 * by calling auth-service's {@code GET /api/v1/me/context} — auth-service remains the single source
 * of truth for token validity (signature, expiry, {@code token_version} revocation, user status);
 * the gateway never parses or verifies the JWT itself.
 */
@Component
public class AuthContextClient {

    private final WebClient authServiceWebClient;

    public AuthContextClient(WebClient authServiceWebClient) {
        this.authServiceWebClient = authServiceWebClient;
    }

    public Mono<GatewayContext> resolve(String authorizationHeader, String requestId) {
        return authServiceWebClient.get()
                .uri("/api/v1/me/context")
                .header(HttpHeaders.AUTHORIZATION, authorizationHeader)
                .header("X-Request-Id", requestId)
                .retrieve()
                .onStatus(status -> status.value() == 401 || status.value() == 403,
                        response -> Mono.error(new GatewayApiException(
                                HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Invalid or expired access token")))
                .onStatus(org.springframework.http.HttpStatusCode::isError,
                        response -> Mono.error(new GatewayApiException(
                                HttpStatus.BAD_GATEWAY, "AUTH_SERVICE_ERROR", "Auth service returned an error")))
                .bodyToMono(GatewayContext.class)
                .onErrorMap(e -> !(e instanceof GatewayApiException), e -> new GatewayApiException(
                        HttpStatus.SERVICE_UNAVAILABLE, "AUTH_SERVICE_UNAVAILABLE",
                        "Auth service is unreachable or timed out — failing closed"));
    }
}
