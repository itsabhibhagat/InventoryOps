package com.InventoryOps.payment.controller;

import com.InventoryOps.payment.dto.WebhookPayload;
import com.InventoryOps.payment.entity.WebhookEvent;
import com.InventoryOps.payment.repository.WebhookEventRepository;
import com.InventoryOps.payment.service.PaymentService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;

/**
 * Provider callbacks. This endpoint is reachable from the public internet and it changes the state
 * of money, so it is the most attacked surface in the service.
 *
 * <p>Hardened against the three ways the previous version could be abused: an unsigned request was
 * accepted whenever the secret was unset or the header simply omitted; the signature was compared
 * with {@code String.equals}, which leaks timing; and {@code /webhooks/simulate} would happily mark
 * any payout COMPLETED with no authentication at all, in any environment.
 */
@RestController
@RequestMapping("/webhooks")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Payment Webhooks", description = "Provider callback endpoints for payout status updates")
public class WebhookController {

    private final PaymentService paymentService;
    private final WebhookEventRepository webhookEventRepository;
    private final ObjectMapper objectMapper;

    @Value("${app.razorpay.webhook-secret:}")
    private String razorpayWebhookSecret;

    @Value("${app.payment.simulated-webhook-enabled:false}")
    private boolean simulatedWebhookEnabled;

    @PostMapping("/razorpay")
    @Operation(summary = "RazorpayX webhook callback")
    public ResponseEntity<String> handleRazorpayWebhook(
            @RequestBody String rawBody,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
            @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String providerEventId) {

        if (razorpayWebhookSecret == null || razorpayWebhookSecret.isBlank()) {
            // Refusing is the safe default: without a secret we cannot tell a real callback from a
            // forged one, and accepting anyway would let anyone mark payouts as settled.
            log.error("Razorpay webhook received but app.razorpay.webhook-secret is not configured — rejecting");
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body("Webhook secret not configured");
        }
        if (signature == null || !verifySignature(rawBody, signature, razorpayWebhookSecret)) {
            log.warn("Rejected Razorpay webhook with missing or invalid signature");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Invalid signature");
        }

        try {
            JsonNode root = objectMapper.readTree(rawBody);
            JsonNode entity = root.path("payload").path("payout").path("entity");
            String payoutId = entity.path("id").asText(null);
            String status = entity.path("status").asText(null);
            String failureReason = entity.path("failure_reason").asText(null);
            String eventType = root.path("event").asText(null);

            String dedupKey = providerEventId != null ? providerEventId
                    : eventType + ":" + payoutId + ":" + status;

            if (webhookEventRepository.existsByProviderEventId(dedupKey)) {
                // Providers retry aggressively; replaying a settlement is not harmless.
                log.info("Duplicate Razorpay webhook {} ignored", dedupKey);
                return ResponseEntity.ok("Duplicate ignored");
            }

            WebhookEvent record = WebhookEvent.builder()
                    .providerEventId(dedupKey)
                    .providerType("RAZORPAY")
                    .eventType(eventType)
                    .providerPayoutId(payoutId)
                    .rawPayload(rawBody)
                    .build();
            webhookEventRepository.save(record);

            log.info("Razorpay webhook: event={}, payoutId={}, status={}", eventType, payoutId, status);
            paymentService.handleProviderWebhook(payoutId, status, blankToNull(failureReason));

            record.setProcessedAt(LocalDateTime.now());
            webhookEventRepository.save(record);
        } catch (Exception e) {
            log.error("Failed to process Razorpay webhook: {}", e.getMessage(), e);
            // 5xx, not 4xx: a parse failure on our side is our bug, and providers only retry on 5xx.
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Processing error");
        }
        return ResponseEntity.ok("OK");
    }

    @PostMapping("/simulate")
    @Operation(summary = "Simulate a provider webhook (disabled unless explicitly enabled)")
    public ResponseEntity<String> simulateWebhook(@RequestBody WebhookPayload payload) {
        if (!simulatedWebhookEnabled) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Not available");
        }
        log.info("[SIMULATED] webhook payoutId={}, status={}", payload.providerPayoutId(), payload.status());
        paymentService.handleProviderWebhook(
                payload.providerPayoutId(), payload.status(), payload.failureReason());
        return ResponseEntity.ok("Simulated webhook processed");
    }

    private boolean verifySignature(String body, String signature, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = mac.doFinal(body.getBytes(StandardCharsets.UTF_8));
            // Constant-time comparison: String.equals returns early on the first differing byte,
            // which is enough to brute-force a signature one character at a time.
            return MessageDigest.isEqual(hexToBytes(signature), expected);
        } catch (Exception e) {
            log.error("Signature verification failed: {}", e.getMessage());
            return false;
        }
    }

    private static byte[] hexToBytes(String hex) {
        if (hex == null || hex.length() % 2 != 0) {
            return new byte[0];
        }
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank() || "null".equals(value)) ? null : value;
    }
}
