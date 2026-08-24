package com.InventoryOps.apigateway.exception;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Gateway-level equivalent of every other service's {@code GlobalExceptionHandler} — same {@link
 * ApiError} response shape, but implemented as a {@link WebExceptionHandler} because Gateway has no
 * annotated {@code @RestController}s for {@code @RestControllerAdvice} to intercept; filter
 * exceptions (auth failures, downstream-unreachable) surface through the reactive error pipeline
 * instead.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GlobalErrorWebExceptionHandler implements WebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalErrorWebExceptionHandler.class);

    private final ObjectMapper objectMapper;

    public GlobalErrorWebExceptionHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        HttpStatus status;
        String code;
        String message;

        if (ex instanceof GatewayApiException gae) {
            status = gae.getStatus();
            code = gae.getCode();
            message = gae.getMessage();
            if (status.is5xxServerError()) {
                log.error("Gateway exception [{}]: {}", code, message, ex);
            } else {
                log.warn("Gateway exception [{}]: {}", code, message);
            }
        } else if (ex instanceof ResponseStatusException rse) {
            status = HttpStatus.valueOf(rse.getStatusCode().value());
            code = status == HttpStatus.NOT_FOUND ? "NOT_FOUND" : "REQUEST_ERROR";
            message = rse.getReason() != null ? rse.getReason() : status.getReasonPhrase();
            log.warn("Gateway routing exception [{}]: {}", code, message);
        } else {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
            code = "INTERNAL_ERROR";
            message = "An unexpected error occurred";
            log.error("Unhandled gateway exception", ex);
        }

        String requestId = exchange.getRequest().getHeaders().getFirst("X-Request-Id");
        if (requestId == null || requestId.isBlank()) {
            requestId = UUID.randomUUID().toString();
        }

        ServerHttpResponse response = exchange.getResponse();
        if (response.isCommitted()) {
            return Mono.error(ex);
        }
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        ApiError body = ApiError.of(code, message, requestId);
        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(body);
        } catch (Exception serializationFailure) {
            bytes = ("{\"error\":{\"code\":\"INTERNAL_ERROR\",\"message\":\"error serialization failed\"}}")
                    .getBytes(StandardCharsets.UTF_8);
        }
        return response.writeWith(Mono.just(response.bufferFactory().wrap(bytes)));
    }
}
