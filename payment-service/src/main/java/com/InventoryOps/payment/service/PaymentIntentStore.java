package com.InventoryOps.payment.service;

import com.InventoryOps.payment.dto.CreatePaymentRequest;
import com.InventoryOps.payment.dto.PaymentEventPayload;
import com.InventoryOps.payment.entity.*;
import com.InventoryOps.payment.enums.*;
import com.InventoryOps.payment.event.EventEnvelope;
import com.InventoryOps.payment.repository.*;
import com.InventoryOps.payment.service.provider.ProviderResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * All database work for a payout, split out from {@link PaymentServiceImpl} for one specific
 * reason: <b>the provider call must not happen inside a database transaction.</b>
 *
 * <p>The previous implementation opened a transaction, called Razorpay over the network from inside
 * it, then committed. Two things go wrong with that. First, a slow provider holds a database
 * connection and its locks open for the whole round-trip — at payroll scale that exhausts the pool.
 * Second, and far worse, if anything after the provider call caused a rollback, the payout still
 * happened at the bank while this service kept no record of it: real money out, no row, and the next
 * retry pays it again.
 *
 * <p>So the flow is three separate steps: {@link #reserve} commits the intent (and its idempotency
 * key) <i>before</i> any money moves, the provider is called with no transaction open, and
 * {@link #recordResult} commits the outcome afterwards. If the process dies between steps, the
 * reserved intent is still there in a non-terminal state and reconciliation resolves it against the
 * provider — the failure mode is "a payment we must look up", never "a payment we lost".
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentIntentStore {

    private final PaymentIntentRepository paymentIntentRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final PaymentEventOutboxRepository outboxRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final PaymentIdGenerator idGenerator;
    private final ObjectMapper objectMapper;

    /** @param replay true when this key was already used — the caller must NOT call the provider again. */
    public record Reservation(PaymentIntent intent, boolean replay) {
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Reservation reserve(UUID organizationId,
                               CreatePaymentRequest request,
                               PayoutBatch batch,
                               PaymentProviderType providerType,
                               PaymentMode paymentMode,
                               String currency) {
        if (request.idempotencyKey() != null && !request.idempotencyKey().isBlank()) {
            Optional<PaymentIntent> existing = paymentIntentRepository
                    .findByOrganizationIdAndIdempotencyKey(organizationId, request.idempotencyKey());
            if (existing.isPresent()) {
                log.info("Idempotent replay of key {} for org {} -> {}",
                        request.idempotencyKey(), organizationId, existing.get().getPaymentIntentId());
                return new Reservation(existing.get(), true);
            }
        }

        PaymentIntent intent = new PaymentIntent();
        intent.setPaymentIntentId(idGenerator.generatePaymentIntentId());
        intent.setOrganizationId(organizationId);
        intent.setPayoutBatch(batch);
        intent.setPaymentType(request.type() != null ? request.type() : PaymentType.SALARY);
        intent.setReferenceId(request.referenceId());
        intent.setIdempotencyKey(emptyToNull(request.idempotencyKey()));
        intent.setAmount(request.amount());
        intent.setCurrency(currency);
        intent.setPayeeName(request.payeeName());
        intent.setPayeeBankAccount(request.payeeBankAccount());
        intent.setPayeeBankName(request.payeeBankName());
        intent.setPayeeIfsc(request.payeeIfsc());
        intent.setPayeeEmployeeId(request.payeeEmployeeId());
        intent.setPaymentMode(paymentMode);
        intent.setProviderType(providerType);
        intent.setStatus(PaymentStatus.CREATED);
        intent.setMetadata(request.metadata());

        try {
            intent = paymentIntentRepository.saveAndFlush(intent);
        } catch (DataIntegrityViolationException e) {
            // Two concurrent requests raced on the same idempotency key; the unique index is the
            // referee. Whoever lost re-reads the winner's row rather than creating a second payout.
            PaymentIntent winner = paymentIntentRepository
                    .findByOrganizationIdAndIdempotencyKey(organizationId, request.idempotencyKey())
                    .orElseThrow(() -> e);
            log.warn("Concurrent create for idempotency key {} — returning existing intent {}",
                    request.idempotencyKey(), winner.getPaymentIntentId());
            return new Reservation(winner, true);
        }

        writeOutboxEvent(intent, "PaymentCreated");
        return new Reservation(intent, false);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PaymentIntent recordResult(Long intentId, ProviderResponse response) {
        PaymentIntent intent = paymentIntentRepository.findById(intentId).orElseThrow();

        PaymentTransaction transaction = newTransaction(intent);
        transaction.setProviderReference(response.providerReference());
        transaction.setProviderRawResponse(response.rawResponse());

        if (response.success()) {
            intent.setProviderContactId(response.contactId());
            intent.setProviderFundAccountId(response.fundAccountId());
            intent.setProviderPayoutId(response.payoutId());
            intent.setProviderReference(response.providerReference());
            intent.setInitiatedAt(LocalDateTime.now());

            if ("COMPLETED".equals(response.status())) {
                intent.setStatus(PaymentStatus.COMPLETED);
                intent.setCompletedAt(LocalDateTime.now());
                transaction.setStatus(TransactionStatus.SUCCESS);
                transaction.setCompletedAt(LocalDateTime.now());
                writeOutboxEvent(intent, "PaymentCompleted");
            } else {
                // The normal path for a real bank payout: accepted by the provider, not yet settled.
                // Terminal status arrives later by webhook or reconciliation.
                intent.setStatus(PaymentStatus.INITIATED);
                transaction.setStatus(TransactionStatus.PENDING);
            }
        } else {
            intent.setStatus(PaymentStatus.FAILED);
            intent.setFailureReason(response.failureReason());
            transaction.setStatus(TransactionStatus.FAILED);
            transaction.setFailureReason(response.failureReason());
            writeOutboxEvent(intent, "PaymentFailed");
        }

        paymentTransactionRepository.save(transaction);
        return paymentIntentRepository.save(intent);
    }

    /**
     * The provider call ended in an unknown state (timeout, connection reset, unreadable response).
     * The payout is left non-terminal and flagged, because declaring it FAILED here would be a lie
     * that leads directly to paying the same salary twice.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PaymentIntent recordUnknownOutcome(Long intentId, String detail) {
        PaymentIntent intent = paymentIntentRepository.findById(intentId).orElseThrow();
        intent.setStatus(PaymentStatus.PROCESSING);
        intent.setProviderOutcomeUnknown(true);
        intent.setFailureReason("Provider outcome unknown, pending reconciliation: " + detail);
        intent.setInitiatedAt(LocalDateTime.now());

        PaymentTransaction transaction = newTransaction(intent);
        transaction.setStatus(TransactionStatus.PROCESSING);
        transaction.setFailureReason(detail);
        paymentTransactionRepository.save(transaction);

        log.error("Payout {} left in UNKNOWN provider state — reconciliation will resolve it: {}",
                intent.getPaymentIntentId(), detail);
        return paymentIntentRepository.save(intent);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveIdempotencyRecord(UUID organizationId, String key, String paymentIntentId,
                                      String responseBody, int ttlHours) {
        if (key == null || key.isBlank()) {
            return;
        }
        if (idempotencyRecordRepository.findByOrganizationIdAndIdempotencyKey(organizationId, key).isPresent()) {
            return;
        }
        IdempotencyRecord record = new IdempotencyRecord();
        record.setOrganizationId(organizationId);
        record.setIdempotencyKey(key);
        record.setPaymentIntentId(paymentIntentId);
        record.setResponseStatus(202);
        record.setResponseBody(responseBody);
        record.setExpiresAt(LocalDateTime.now().plusHours(ttlHours));
        try {
            idempotencyRecordRepository.save(record);
        } catch (DataIntegrityViolationException e) {
            log.debug("Idempotency record for {} already written concurrently", key);
        }
    }

    public void writeOutboxEvent(PaymentIntent intent, String eventType) {
        UUID eventId = UUID.randomUUID();
        PaymentEventOutbox outbox = new PaymentEventOutbox();
        outbox.setEventId(eventId);
        outbox.setOrganizationId(intent.getOrganizationId());
        outbox.setEventType(eventType);
        outbox.setAggregateId(intent.getPaymentIntentId());
        outbox.setStatus(OutboxStatus.PENDING);
        try {
            Map<String, Object> payload = objectMapper.convertValue(
                    PaymentEventPayload.from(intent), new com.fasterxml.jackson.core.type.TypeReference<>() {
                    });
            EventEnvelope envelope = EventEnvelope.of(
                    eventId, eventType, intent.getOrganizationId(), intent.getPaymentIntentId(), payload);
            outbox.setPayload(objectMapper.writeValueAsString(envelope));
        } catch (Exception e) {
            // Serialization failure must fail the business transaction, not silently ship an event
            // with an empty body — Payroll would then never learn the payslip was paid.
            throw new IllegalStateException("Failed to serialize payment outbox event " + eventType, e);
        }
        outboxRepository.save(outbox);
    }

    private PaymentTransaction newTransaction(PaymentIntent intent) {
        PaymentTransaction transaction = new PaymentTransaction();
        transaction.setTransactionId(idGenerator.generateTransactionId());
        transaction.setPaymentIntent(intent);
        transaction.setOrganizationId(intent.getOrganizationId());
        transaction.setProviderType(intent.getProviderType());
        transaction.setPaymentMode(intent.getPaymentMode());
        transaction.setAmount(intent.getAmount());
        transaction.setAttemptNumber(
                paymentTransactionRepository.findByPaymentIntentOrderByCreatedAtDesc(intent).size() + 1);
        return transaction;
    }

    private static String emptyToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }
}
