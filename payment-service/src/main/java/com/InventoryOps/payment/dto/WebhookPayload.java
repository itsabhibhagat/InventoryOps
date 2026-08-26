package com.InventoryOps.payment.dto;

public record WebhookPayload(
    String event,
    String entityType,
    String providerPayoutId,
    String providerReference,
    String status,
    String failureReason,
    String mode,
    java.time.Instant timestamp
) {}
