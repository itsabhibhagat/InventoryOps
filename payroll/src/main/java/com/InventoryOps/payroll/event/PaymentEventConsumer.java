package com.InventoryOps.payroll.event;

import com.InventoryOps.payroll.entity.Payslip;
import com.InventoryOps.payroll.entity.ProcessedEvent;
import com.InventoryOps.payroll.enums.PayslipPaymentStatus;
import com.InventoryOps.payroll.repository.PayslipRepository;
import com.InventoryOps.payroll.repository.ProcessedEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Closes the Payroll -> Payment -> Payroll loop (Section 14): Payment publishes the outcome of each
 * payout and the corresponding payslip is marked PAID, FAILED or REVERSED.
 *
 * <p>This half of the loop simply did not exist. Payment wrote perfectly good events to
 * {@code payment.events} and nothing in the platform ever read them, so every payslip stayed at its
 * calculated state forever and no one could tell from Payroll whether an employee had been paid.
 *
 * <p>Idempotent by {@code event_id} for the same reason as the employee consumer: at-least-once
 * delivery means a rebalance can hand us the same settlement twice.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentEventConsumer {

    private final ObjectMapper objectMapper;
    private final ProcessedEventRepository processedEventRepository;
    private final PayslipRepository payslipRepository;

    @KafkaListener(topics = "${app.kafka.topic.payment-events:payment.events}",
            groupId = "${app.kafka.consumer.payment-group-id:payroll-service-payment-events}")
    @Transactional
    public void onMessage(String message) {
        EventEnvelope envelope;
        try {
            envelope = objectMapper.readValue(message, EventEnvelope.class);
        } catch (Exception e) {
            log.error("Unparseable payment.events message, skipping: {}", e.getMessage());
            return;
        }

        if (envelope.eventId() != null && processedEventRepository.existsById(envelope.eventId())) {
            log.debug("Skipping already-processed payment event {}", envelope.eventId());
            return;
        }

        Map<String, Object> payload = envelope.payload();
        if (payload == null) {
            log.warn("Payment event {} carried no payload", envelope.eventId());
            return;
        }

        String paymentIntentId = stringValue(payload, "paymentIntentId");
        String referenceId = stringValue(payload, "referenceId");

        Optional<Payslip> match = resolvePayslip(paymentIntentId, referenceId, envelope.organizationId());
        if (match.isEmpty()) {
            // Payment also serves supplier payments and other non-salary flows; those legitimately
            // have no payslip. Not an error.
            log.debug("Payment event {} ({}) does not correspond to a payslip",
                    envelope.eventType(), paymentIntentId);
            recordProcessed(envelope);
            return;
        }

        Payslip payslip = match.get();
        String failureReason = stringValue(payload, "failureReason");

        switch (envelope.eventType()) {
            case "PaymentCompleted" -> {
                payslip.setPaymentStatus(PayslipPaymentStatus.PAID);
                payslip.setPaidAt(LocalDateTime.now());
                payslip.setPaymentFailureReason(null);
                log.info("Payslip {} marked PAID via {}", payslip.getId(), paymentIntentId);
            }
            case "PaymentFailed" -> {
                payslip.setPaymentStatus(PayslipPaymentStatus.FAILED);
                payslip.setPaymentFailureReason(failureReason);
                log.warn("Payslip {} payment FAILED ({}): {}", payslip.getId(), paymentIntentId, failureReason);
            }
            case "PaymentReversed" -> {
                // The bank sent the money back. The employee has not been paid, whatever we said
                // earlier — this must be re-payable, so it goes back to a payable state.
                payslip.setPaymentStatus(PayslipPaymentStatus.REVERSED);
                payslip.setPaidAt(null);
                payslip.setPaymentFailureReason(failureReason != null ? failureReason : "Reversed by bank");
                log.warn("Payslip {} payment REVERSED ({})", payslip.getId(), paymentIntentId);
            }
            case "PaymentCreated" -> {
                if (payslip.getPaymentStatus() == PayslipPaymentStatus.NOT_STARTED) {
                    payslip.setPaymentStatus(PayslipPaymentStatus.INITIATED);
                    payslip.setPaymentIntentId(paymentIntentId);
                }
            }
            default -> log.debug("Ignoring payment event type {}", envelope.eventType());
        }

        payslipRepository.save(payslip);
        recordProcessed(envelope);
    }

    /**
     * Matches on the payment intent id first, falling back to the payslip id Payroll originally sent
     * as the payment's reference. The fallback matters when the synchronous batch response was lost:
     * the payslip then has no intent id stored, but the event still identifies it.
     */
    private Optional<Payslip> resolvePayslip(String paymentIntentId, String referenceId, UUID organizationId) {
        if (paymentIntentId != null) {
            Optional<Payslip> byIntent = payslipRepository.findByPaymentIntentId(paymentIntentId);
            if (byIntent.isPresent()) {
                return byIntent.filter(p -> tenantMatches(p, organizationId));
            }
        }
        if (referenceId != null) {
            try {
                return payslipRepository.findById(Long.valueOf(referenceId))
                        .filter(p -> tenantMatches(p, organizationId));
            } catch (NumberFormatException ignored) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    /**
     * A payment event must never be allowed to modify another organization's payslip, even though
     * the intent id that carried it is globally unique.
     */
    private boolean tenantMatches(Payslip payslip, UUID organizationId) {
        if (organizationId == null || payslip.getOrganizationId() == null) {
            return true;
        }
        boolean matches = organizationId.equals(payslip.getOrganizationId());
        if (!matches) {
            log.error("Payment event for org {} resolved to payslip {} owned by org {} — refusing to apply",
                    organizationId, payslip.getId(), payslip.getOrganizationId());
        }
        return matches;
    }

    private void recordProcessed(EventEnvelope envelope) {
        if (envelope.eventId() == null) {
            return;
        }
        processedEventRepository.save(ProcessedEvent.builder()
                .eventId(envelope.eventId())
                .eventType(envelope.eventType())
                .processedAt(LocalDateTime.now())
                .build());
    }

    private static String stringValue(Map<String, Object> payload, String key) {
        Object value = payload.get(key);
        return value == null ? null : String.valueOf(value);
    }
}
