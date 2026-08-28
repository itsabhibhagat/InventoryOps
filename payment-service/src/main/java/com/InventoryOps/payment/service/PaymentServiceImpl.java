package com.InventoryOps.payment.service;

import com.InventoryOps.payment.dto.*;
import com.InventoryOps.payment.entity.*;
import com.InventoryOps.payment.enums.*;
import com.InventoryOps.payment.exception.PaymentProcessingException;
import com.InventoryOps.payment.exception.ResourceNotFoundException;
import com.InventoryOps.payment.repository.*;
import com.InventoryOps.payment.security.RequirePermission;
import com.InventoryOps.payment.security.ServiceStatusGuard;
import com.InventoryOps.payment.service.provider.*;
import com.InventoryOps.payment.tenant.TenantContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Salary disbursement to employee bank accounts.
 *
 * <p>The write path is deliberately <b>not</b> a single transaction. It is: reserve the intent
 * (committed) → call the provider with no transaction open → record the outcome (committed). See
 * {@link PaymentIntentStore} for why that ordering is the whole point.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PaymentServiceImpl implements PaymentService {

    private final PaymentIntentRepository paymentIntentRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final PaymentRefundRepository paymentRefundRepository;
    private final PaymentIntentStore paymentIntentStore;
    private final PayoutBatchStore payoutBatchStore;
    private final PayeeAccountService payeeAccountService;
    private final PaymentProviderFactory paymentProviderFactory;
    private final PaymentIdGenerator paymentIdGenerator;
    private final BankAccountValidator bankAccountValidator;
    private final ObjectMapper objectMapper;
    private final ServiceStatusGuard serviceStatusGuard;

    @Value("${app.service-name:PAYMENT}")
    private String serviceName;

    @Value("${app.payment.default-provider:SIMULATED}")
    private String defaultProviderName;

    @Value("${app.payment.default-currency:INR}")
    private String defaultCurrency;

    @Value("${app.idempotency.ttl-hours:24}")
    private int idempotencyTtlHours;

    @Value("${app.razorpay.default-payout-mode:NEFT}")
    private String defaultPayoutMode;

    // ------------------------------------------------------------------ create
    //
    // No @RequirePermission on createPayment/createBatchPayout: both are reachable only via
    // InternalPaymentController (/internal/v1/payments/**), which authenticates the caller
    // (Payroll) via a service credential, not a user token (architecture doc Section 8/24 —
    // "internal endpoints require... a signed internal JWT... distinct from user tokens"). Payroll
    // already checked the acting user's own payroll.process permission before ever making this
    // call; re-checking a payment.* permission here would require Payroll to forward the user's
    // resolved permission set on a service-to-service call, which the doc's model doesn't call
    // for. The service-status check (Section 6 step 4 — org-level, not user-permission-level)
    // still applies to both, called directly here since PermissionAspect's pointcut only fires
    // for @RequirePermission-annotated methods.

    @Override
    public CreatePaymentResponse createPayment(CreatePaymentRequest request) {
        UUID organizationId = TenantContext.getOrganizationId();
        serviceStatusGuard.ensureEnabled(organizationId, serviceName);
        bankAccountValidator.validateBankDetails(
                request.payeeName(), request.payeeBankAccount(), request.payeeIfsc(), request.amount());
        return CreatePaymentResponse.from(execute(organizationId, request, null));
    }

    @Override
    public BatchPayoutResponse createBatchPayout(BatchPayoutRequest request) {
        UUID organizationId = TenantContext.getOrganizationId();
        serviceStatusGuard.ensureEnabled(organizationId, serviceName);
        UUID actor = TenantContext.getUserId();
        String currency = request.currency() != null ? request.currency() : defaultCurrency;

        PayoutBatch existing = payoutBatchStore.findBySource(organizationId, request.sourceReferenceId()).orElse(null);
        if (existing != null) {
            log.info("Payout batch for source {} already exists ({}) — returning it instead of paying again",
                    request.sourceReferenceId(), existing.getBatchId());
            return getBatchStatus(existing.getBatchId());
        }

        BigDecimal total = request.items().stream()
                .map(BatchPayoutRequest.Item::amountOrZero)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        PayoutBatch batch = payoutBatchStore.createOrGet(organizationId, paymentIdGenerator.generateBatchId(),
                request.sourceReferenceId(), request.items().size(), total, currency, actor);

        List<BatchPayoutResponse.ItemResult> results = new ArrayList<>();
        int succeeded = 0;
        int failed = 0;

        for (BatchPayoutRequest.Item item : request.items()) {
            try {
                bankAccountValidator.validateBankDetails(
                        item.payeeName(), item.payeeBankAccount(), item.payeeIfsc(), item.amount());

                CreatePaymentRequest single = new CreatePaymentRequest(
                        request.type() != null ? request.type() : PaymentType.SALARY,
                        item.referenceId(), item.amount(), item.payeeEmployeeId(), item.payeeName(),
                        item.payeeBankAccount(), item.payeeBankName(), item.payeeIfsc(),
                        item.idempotencyKey(), currency, request.paymentMode(), item.metadata());

                PaymentIntent intent = execute(organizationId, single, batch);
                boolean itemFailed = intent.getStatus() == PaymentStatus.FAILED;
                if (itemFailed) {
                    failed++;
                } else {
                    succeeded++;
                }
                results.add(new BatchPayoutResponse.ItemResult(item.referenceId(), item.payeeEmployeeId(),
                        intent.getPaymentIntentId(), intent.getStatus().name(), intent.getAmount(),
                        intent.getFailureReason()));
            } catch (Exception e) {
                // One bad bank account must not abort the other 499 salaries in the run.
                failed++;
                log.error("Payout item {} in batch {} failed: {}",
                        item.referenceId(), batch.getBatchId(), e.getMessage());
                results.add(new BatchPayoutResponse.ItemResult(item.referenceId(), item.payeeEmployeeId(),
                        null, PaymentStatus.FAILED.name(), item.amount(), e.getMessage()));
            }
        }

        PayoutBatch finalised = payoutBatchStore.finalise(batch.getId(), succeeded, failed);
        log.info("Payout batch {} finished: {} succeeded, {} failed of {}",
                finalised.getBatchId(), succeeded, failed, finalised.getTotalItems());
        return BatchPayoutResponse.from(finalised, results);
    }

    /**
     * Reserve → pay → record. The provider call sits between two committed transactions, never
     * inside one.
     */
    private PaymentIntent execute(UUID organizationId, CreatePaymentRequest request, PayoutBatch batch) {
        PaymentProviderType providerType = PaymentProviderType.valueOf(defaultProviderName);
        PaymentMode paymentMode = request.paymentMode() != null
                ? request.paymentMode() : PaymentMode.valueOf(defaultPayoutMode);
        String currency = request.currency() != null ? request.currency() : defaultCurrency;

        PaymentIntentStore.Reservation reservation =
                paymentIntentStore.reserve(organizationId, request, batch, providerType, paymentMode, currency);

        if (reservation.replay()) {
            // Already paid (or already in flight) under this idempotency key. Returning the original
            // intent is the entire safety guarantee against duplicate salary payments.
            return reservation.intent();
        }

        PaymentIntent intent = reservation.intent();
        PaymentProviderAdapter adapter = paymentProviderFactory.getAdapter(providerType);

        try {
            ProviderPayeeRegistration payee = payeeAccountService.resolve(intent, adapter);
            ProviderResponse response = adapter.initiatePayout(
                    ProviderPayoutRequest.from(intent, payee.contactId(), payee.fundAccountId()));
            PaymentIntent updated = paymentIntentStore.recordResult(intent.getId(), response);
            persistIdempotencyResponse(organizationId, request, updated);
            return updated;
        } catch (ProviderTimeoutException e) {
            PaymentIntent updated = paymentIntentStore.recordUnknownOutcome(intent.getId(), e.getMessage());
            persistIdempotencyResponse(organizationId, request, updated);
            return updated;
        } catch (PaymentProcessingException e) {
            PaymentIntent updated = paymentIntentStore.recordResult(intent.getId(),
                    ProviderResponse.failed(e.getMessage()));
            persistIdempotencyResponse(organizationId, request, updated);
            return updated;
        } catch (Exception e) {
            // Unclassified failure: treat as unknown, not failed. Money may have moved.
            log.error("Unclassified provider failure for intent {}", intent.getPaymentIntentId(), e);
            PaymentIntent updated = paymentIntentStore.recordUnknownOutcome(
                    intent.getId(), e.getClass().getSimpleName() + ": " + e.getMessage());
            persistIdempotencyResponse(organizationId, request, updated);
            return updated;
        }
    }

    private void persistIdempotencyResponse(UUID organizationId, CreatePaymentRequest request, PaymentIntent intent) {
        if (request.idempotencyKey() == null || request.idempotencyKey().isBlank()) {
            return;
        }
        try {
            paymentIntentStore.saveIdempotencyRecord(organizationId, request.idempotencyKey(),
                    intent.getPaymentIntentId(),
                    objectMapper.writeValueAsString(CreatePaymentResponse.from(intent)), idempotencyTtlHours);
        } catch (Exception e) {
            // The idempotency record is a convenience cache; the unique index on payment_intent is
            // the real guarantee, so failing to write it must not fail the payment.
            log.warn("Could not store idempotency record for key {}: {}", request.idempotencyKey(), e.getMessage());
        }
    }

    // ------------------------------------------------------------------ webhook

    @Override
    @Transactional
    public void handleProviderWebhook(String providerPayoutId, String status, String failureReason) {
        PaymentIntent intent = paymentIntentRepository.findByProviderPayoutId(providerPayoutId).orElse(null);
        if (intent == null) {
            log.warn("Webhook for unknown payout id {} — ignoring", providerPayoutId);
            return;
        }

        PaymentStatus current = intent.getStatus();
        PaymentStatus incoming = mapProviderStatus(status);

        if (!isTransitionAllowed(current, incoming)) {
            log.info("Ignoring {} -> {} for payout {} (not a permitted transition)",
                    current, incoming, intent.getPaymentIntentId());
            return;
        }

        intent.setStatus(incoming);
        intent.setProviderOutcomeUnknown(false);
        if (failureReason != null && !failureReason.isBlank()) {
            intent.setFailureReason(failureReason);
        }

        switch (incoming) {
            case COMPLETED -> {
                intent.setCompletedAt(LocalDateTime.now());
                paymentIntentStore.writeOutboxEvent(intent, "PaymentCompleted");
            }
            case REVERSED -> {
                // Money went out and came back. Payroll must un-mark the payslip as paid, so this
                // is published even when the payment had already been reported completed.
                intent.setReversedAt(LocalDateTime.now());
                paymentIntentStore.writeOutboxEvent(intent, "PaymentReversed");
            }
            case FAILED -> paymentIntentStore.writeOutboxEvent(intent, "PaymentFailed");
            default -> log.debug("Payout {} now {}", intent.getPaymentIntentId(), incoming);
        }

        paymentIntentRepository.save(intent);
        syncTransactions(intent, incoming, failureReason);
    }

    private void syncTransactions(PaymentIntent intent, PaymentStatus newStatus, String failureReason) {
        List<PaymentTransaction> transactions =
                paymentTransactionRepository.findByPaymentIntentOrderByCreatedAtDesc(intent);
        for (PaymentTransaction tx : transactions) {
            if (tx.getStatus() == TransactionStatus.SUCCESS || tx.getStatus() == TransactionStatus.FAILED) {
                continue;
            }
            switch (newStatus) {
                case COMPLETED -> {
                    tx.setStatus(TransactionStatus.SUCCESS);
                    tx.setCompletedAt(LocalDateTime.now());
                }
                case REVERSED -> {
                    tx.setStatus(TransactionStatus.REVERSED);
                    tx.setFailureReason(failureReason);
                }
                case FAILED -> {
                    tx.setStatus(TransactionStatus.FAILED);
                    tx.setFailureReason(failureReason);
                }
                default -> tx.setStatus(TransactionStatus.PROCESSING);
            }
            paymentTransactionRepository.save(tx);
        }
    }

    /**
     * A settled payout is not the end of the story: banks reverse credits days later. The previous
     * implementation treated COMPLETED as final and dropped reversal webhooks entirely, so a
     * bounced salary stayed marked as paid forever.
     */
    private boolean isTransitionAllowed(PaymentStatus current, PaymentStatus incoming) {
        if (current == incoming) {
            return false;
        }
        return switch (current) {
            case COMPLETED -> incoming == PaymentStatus.REVERSED;
            case REVERSED, CANCELLED -> false;
            case FAILED -> incoming == PaymentStatus.COMPLETED || incoming == PaymentStatus.REVERSED;
            default -> true;
        };
    }

    private PaymentStatus mapProviderStatus(String status) {
        if (status == null) {
            return PaymentStatus.PROCESSING;
        }
        return switch (status.toLowerCase()) {
            case "processed" -> PaymentStatus.COMPLETED;
            case "reversed" -> PaymentStatus.REVERSED;
            case "failed", "rejected" -> PaymentStatus.FAILED;
            case "cancelled" -> PaymentStatus.CANCELLED;
            case "initiated" -> PaymentStatus.INITIATED;
            case "queued", "pending", "processing" -> PaymentStatus.PROCESSING;
            default -> PaymentStatus.PROCESSING;
        };
    }

    // ------------------------------------------------------------------ refunds

    @Override
    @Transactional
    @RequirePermission("payment.refund")
    public RefundResponse initiateRefund(String paymentIntentId, RefundRequest request) {
        UUID organizationId = TenantContext.getOrganizationId();
        PaymentIntent intent = paymentIntentRepository
                .findByOrganizationIdAndPaymentIntentId(organizationId, paymentIntentId)
                .orElseThrow(() -> new ResourceNotFoundException("PaymentIntent not found: " + paymentIntentId));

        if (intent.getPaymentType() == PaymentType.SALARY) {
            // Guarding this at the domain level, not just at the adapter: a salary that has landed
            // in an employee's account is recovered through a payroll adjustment, never by the
            // employer pulling money back out of a personal account.
            throw new PaymentProcessingException(
                    "Salary payouts cannot be refunded. Recover an overpayment through a deduction in "
                            + "the next payroll period, or wait for a bank reversal if the credit failed.");
        }
        if (intent.getStatus() != PaymentStatus.COMPLETED) {
            throw new PaymentProcessingException("Cannot refund a payment in status " + intent.getStatus());
        }

        BigDecimal alreadyRefunded = paymentRefundRepository.findByPaymentIntent(intent).stream()
                .filter(r -> r.getStatus() != RefundStatus.FAILED)
                .map(PaymentRefund::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (alreadyRefunded.add(request.amount()).compareTo(intent.getAmount()) > 0) {
            throw new PaymentProcessingException("Refund of " + request.amount() + " exceeds the refundable balance ("
                    + intent.getAmount().subtract(alreadyRefunded) + ")");
        }

        PaymentRefund refund = new PaymentRefund();
        refund.setRefundId(paymentIdGenerator.generateRefundId());
        refund.setPaymentIntent(intent);
        refund.setOrganizationId(organizationId);
        refund.setAmount(request.amount());
        refund.setReason(request.reason());
        refund.setStatus(RefundStatus.INITIATED);
        refund = paymentRefundRepository.save(refund);

        PaymentProviderAdapter adapter = paymentProviderFactory.getAdapter(intent.getProviderType());
        ProviderResponse response = adapter.initiateRefund(refund, intent);

        if (response.success() && "COMPLETED".equals(response.status())) {
            refund.setStatus(RefundStatus.COMPLETED);
            refund.setCompletedAt(LocalDateTime.now());
            refund.setProviderRefundReference(response.providerReference());
            paymentIntentStore.writeOutboxEvent(intent, "PaymentRefunded");
        } else if (!response.success()) {
            refund.setStatus(RefundStatus.FAILED);
            refund.setFailureReason(response.failureReason());
        } else {
            refund.setStatus(RefundStatus.PROCESSING);
            refund.setProviderRefundReference(response.providerReference());
        }

        return RefundResponse.from(paymentRefundRepository.save(refund));
    }

    // ------------------------------------------------------------------ reads

    @Override
    @RequirePermission("payment.view")
    public PaymentStatusResponse getPaymentStatus(String paymentIntentId) {
        return paymentIntentRepository
                .findByOrganizationIdAndPaymentIntentId(TenantContext.getOrganizationId(), paymentIntentId)
                .map(PaymentStatusResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("PaymentIntent not found: " + paymentIntentId));
    }

    @Override
    @RequirePermission("payment.view")
    public List<PaymentStatusResponse> getPaymentsByReference(String referenceId) {
        return paymentIntentRepository
                .findByOrganizationIdAndReferenceId(TenantContext.getOrganizationId(), referenceId).stream()
                .map(PaymentStatusResponse::from)
                .toList();
    }

    @Override
    @RequirePermission("payment.view")
    public Page<PaymentHistoryResponse> getPaymentHistory(Pageable pageable) {
        return paymentIntentRepository
                .findByOrganizationIdOrderByCreatedAtDesc(TenantContext.getOrganizationId(), pageable)
                .map(PaymentHistoryResponse::from);
    }

    @Override
    @RequirePermission("payment.view")
    public BatchPayoutResponse getBatchStatus(String batchId) {
        UUID organizationId = TenantContext.getOrganizationId();
        PayoutBatch batch = payoutBatchStore.findByBatchId(organizationId, batchId)
                .orElseThrow(() -> new ResourceNotFoundException("Payout batch not found: " + batchId));

        List<BatchPayoutResponse.ItemResult> items = paymentIntentRepository
                .findByOrganizationIdAndPayoutBatch_BatchId(organizationId, batchId).stream()
                .map(pi -> new BatchPayoutResponse.ItemResult(
                        pi.getReferenceId(), pi.getPayeeEmployeeId(), pi.getPaymentIntentId(),
                        pi.getStatus().name(), pi.getAmount(), pi.getFailureReason()))
                .toList();

        return BatchPayoutResponse.from(batch, items);
    }

    @Override
    @RequirePermission("payment.view")
    public RefundResponse getRefundStatus(String refundId) {
        return paymentRefundRepository
                .findByOrganizationIdAndRefundId(TenantContext.getOrganizationId(), refundId)
                .map(RefundResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Refund not found: " + refundId));
    }
}
