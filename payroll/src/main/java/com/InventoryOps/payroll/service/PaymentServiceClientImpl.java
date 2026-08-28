package com.InventoryOps.payroll.service;

import com.InventoryOps.payroll.dto.PaymentDtos;
import com.InventoryOps.payroll.exception.PayrollProcessingException;
import com.InventoryOps.payroll.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;

/**
 * Synchronous call into Payment Service (Section 16: "Payroll -> Payment ('pay this now') request
 * creation" is explicitly on the synchronous side — Finance needs an immediate answer about whether
 * the run was accepted).
 *
 * <p>Propagates the caller's tenant headers, so Payment attributes the payout to the same
 * organization the payroll belongs to rather than to whatever a request body claimed. The internal
 * service token is a service credential, distinct from the user's token (Section 8/24).
 *
 * <p>The read timeout is generous: a batch of several hundred payouts legitimately takes a while,
 * and a premature client timeout on a request that is still disbursing is the worst possible
 * outcome — Payroll would think the run failed while the bank keeps paying.
 */
@Service
@Slf4j
public class PaymentServiceClientImpl implements PaymentServiceClient {

    private final RestClient restClient;
    private final String internalToken;

    public PaymentServiceClientImpl(
            RestClient.Builder builder,
            @Value("${app.payment-service.base-url:http://localhost:8085}") String baseUrl,
            @Value("${app.payment-service.internal-service-token:dev-internal-token}") String internalToken,
            @Value("${app.payment-service.connect-timeout-ms:5000}") long connectTimeoutMs,
            @Value("${app.payment-service.read-timeout-ms:120000}") long readTimeoutMs) {
        ClientHttpRequestFactorySettings settings = ClientHttpRequestFactorySettings.defaults()
                .withConnectTimeout(Duration.ofMillis(connectTimeoutMs))
                .withReadTimeout(Duration.ofMillis(readTimeoutMs));
        this.restClient = builder
                .baseUrl(baseUrl)
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings))
                .build();
        this.internalToken = internalToken;
    }

    @Override
    public PaymentDtos.BatchResponse createBatchPayout(PaymentDtos.BatchRequest request) {
        try {
            return restClient.post()
                    .uri("/internal/v1/payments/batch")
                    .header("Authorization", "Bearer " + internalToken)
                    .header("X-Org-Id", TenantContext.getOrganizationId().toString())
                    .header("X-User-Id", TenantContext.getUserId().toString())
                    .header("X-Correlation-Id", String.valueOf(TenantContext.getCorrelationId()))
                    .body(request)
                    .retrieve()
                    .body(PaymentDtos.BatchResponse.class);
        } catch (ResourceAccessException e) {
            // Payment may have received and started the batch. Payroll must NOT retry blindly —
            // it re-sends the same sourceReferenceId, which Payment treats as the same batch.
            throw new PayrollProcessingException(
                    "Payment Service did not respond in time for payroll run "
                            + request.sourceReferenceId() + ". The run may still be disbursing; "
                            + "check its payment status before retrying.");
        } catch (RestClientResponseException e) {
            log.error("Payment Service rejected batch {}: {} {}", request.sourceReferenceId(),
                    e.getStatusCode(), e.getResponseBodyAsString());
            throw new PayrollProcessingException("Payment Service rejected the payroll disbursement: "
                    + e.getResponseBodyAsString());
        }
    }
}
