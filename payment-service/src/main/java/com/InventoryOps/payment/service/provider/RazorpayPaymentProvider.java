package com.InventoryOps.payment.service.provider;

import com.InventoryOps.payment.entity.PaymentIntent;
import com.InventoryOps.payment.entity.PaymentRefund;
import com.InventoryOps.payment.enums.PaymentProviderType;
import com.InventoryOps.payment.exception.PaymentProcessingException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/**
 * RazorpayX payout adapter — the real bank rail for salary disbursement (account-to-account via
 * NEFT/RTGS/IMPS/UPI).
 *
 * <p>Three things this adapter is careful about, because they are the difference between a payroll
 * system and an incident:
 *
 * <ul>
 *   <li><b>Payee registration is separate from payment.</b> Contact and fund account are created
 *       once per employee bank account (see {@code PayeeAccountService}) instead of on every payout.
 *   <li><b>Every payout carries an idempotency key.</b> RazorpayX honours
 *       {@code X-Payout-Idempotency}, so a retried request returns the original payout rather than
 *       creating a second transfer.
 *   <li><b>Timeouts are not failures.</b> A network timeout means the payout may well have been
 *       accepted; it raises {@link ProviderTimeoutException} so the caller marks the payment
 *       "unknown, reconcile" instead of "failed, safe to retry".
 * </ul>
 */
@Slf4j
@Component
public class RazorpayPaymentProvider implements PaymentProviderAdapter {

    private final String accountNumber;
    private final boolean queueIfLowBalance;
    private final RestClient restClient;

    public RazorpayPaymentProvider(
            RestClient.Builder builder,
            @Value("${app.razorpay.key-id:}") String keyId,
            @Value("${app.razorpay.key-secret:}") String keySecret,
            @Value("${app.razorpay.account-number:}") String accountNumber,
            @Value("${app.razorpay.base-url:https://api.razorpay.com/v1}") String baseUrl,
            @Value("${app.razorpay.queue-if-low-balance:true}") boolean queueIfLowBalance,
            @Value("${app.razorpay.connect-timeout-ms:5000}") long connectTimeoutMs,
            @Value("${app.razorpay.read-timeout-ms:20000}") long readTimeoutMs) {
        this.accountNumber = accountNumber;
        this.queueIfLowBalance = queueIfLowBalance;
        String authHeader = "Basic " + Base64.getEncoder()
                .encodeToString((keyId + ":" + keySecret).getBytes());
        ClientHttpRequestFactorySettings settings = ClientHttpRequestFactorySettings.defaults()
                .withConnectTimeout(Duration.ofMillis(connectTimeoutMs))
                .withReadTimeout(Duration.ofMillis(readTimeoutMs));
        this.restClient = builder
                .baseUrl(baseUrl)
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings))
                .defaultHeader(HttpHeaders.AUTHORIZATION, authHeader)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    @Override
    public ProviderPayeeRegistration registerPayee(ProviderPayoutRequest request) {
        try {
            Map<String, Object> contactBody = new HashMap<>();
            contactBody.put("name", request.payeeName());
            contactBody.put("type", "employee");
            contactBody.put("reference_id", request.payeeEmployeeId() != null
                    ? request.payeeEmployeeId() : request.referenceId());

            Map<?, ?> contact = restClient.post().uri("/contacts").body(contactBody)
                    .retrieve().body(Map.class);
            String contactId = stringValue(contact, "id");

            Map<String, Object> fundAccountBody = Map.of(
                    "contact_id", contactId,
                    "account_type", "bank_account",
                    "bank_account", Map.of(
                            "name", request.payeeName(),
                            "ifsc", request.payeeIfsc(),
                            "account_number", request.payeeBankAccount()));

            Map<?, ?> fundAccount = restClient.post().uri("/fund_accounts").body(fundAccountBody)
                    .retrieve().body(Map.class);

            return new ProviderPayeeRegistration(contactId, stringValue(fundAccount, "id"));
        } catch (ResourceAccessException e) {
            // Registration creates no money movement, so a timeout here is safely retryable.
            throw new ProviderTimeoutException("Timed out registering payee with RazorpayX", e);
        } catch (RestClientResponseException e) {
            throw new PaymentProcessingException("RazorpayX rejected payee registration for '"
                    + request.payeeName() + "': " + e.getResponseBodyAsString());
        }
    }

    @Override
    public ProviderResponse initiatePayout(ProviderPayoutRequest request) {
        if (request.providerFundAccountId() == null) {
            throw new PaymentProcessingException(
                    "Payee is not registered with RazorpayX; fund account id is required to pay out");
        }
        try {
            Map<String, Object> payoutBody = new HashMap<>();
            payoutBody.put("account_number", accountNumber);
            payoutBody.put("fund_account_id", request.providerFundAccountId());
            // RazorpayX amounts are in paise. Scaling to 2dp first makes a stray third decimal a
            // loud failure rather than a silently truncated salary.
            payoutBody.put("amount", request.amount()
                    .setScale(2, java.math.RoundingMode.UNNECESSARY)
                    .multiply(BigDecimal.valueOf(100)).longValueExact());
            payoutBody.put("currency", request.currency());
            payoutBody.put("mode", request.paymentMode().name());
            payoutBody.put("purpose", "salary");
            payoutBody.put("queue_if_low_balance", queueIfLowBalance);
            payoutBody.put("reference_id", request.paymentIntentId());
            payoutBody.put("narration", truncate(request.narration(), 30));

            Map<?, ?> payout = restClient.post()
                    .uri("/payouts")
                    .header("X-Payout-Idempotency", request.idempotencyKey())
                    .body(payoutBody)
                    .retrieve()
                    .body(Map.class);

            String payoutId = stringValue(payout, "id");
            String status = stringValue(payout, "status");
            log.info("RazorpayX payout {} created for intent {} with status {}",
                    payoutId, request.paymentIntentId(), status);

            // A freshly created payout is never settled, whatever the status string says — the
            // terminal answer comes from the webhook or from reconciliation.
            return ProviderResponse.processing(payoutId, request.providerContactId(),
                    request.providerFundAccountId(), payoutId, String.valueOf(payout));

        } catch (ResourceAccessException e) {
            throw new ProviderTimeoutException(
                    "Timed out calling RazorpayX for payout " + request.paymentIntentId(), e);
        } catch (ArithmeticException e) {
            throw new PaymentProcessingException(
                    "Payout amount " + request.amount() + " is not a whole number of paise");
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().is5xxServerError()) {
                // The provider may have accepted the payout before failing to answer us.
                throw new ProviderTimeoutException(
                        "RazorpayX returned " + e.getStatusCode() + " for payout "
                                + request.paymentIntentId(), e);
            }
            log.warn("RazorpayX rejected payout {}: {}", request.paymentIntentId(), e.getResponseBodyAsString());
            return ProviderResponse.failed(e.getResponseBodyAsString());
        }
    }

    @Override
    public ProviderResponse checkPayoutStatus(String providerPayoutId) {
        try {
            Map<?, ?> response = restClient.get().uri("/payouts/{id}", providerPayoutId)
                    .retrieve().body(Map.class);
            String status = stringValue(response, "status");
            String raw = String.valueOf(response);

            if ("processed".equalsIgnoreCase(status)) {
                return ProviderResponse.success(providerPayoutId, null, null, providerPayoutId, raw);
            }
            if ("reversed".equalsIgnoreCase(status)) {
                return ProviderResponse.reversed(providerPayoutId, raw);
            }
            if ("failed".equalsIgnoreCase(status) || "rejected".equalsIgnoreCase(status)
                    || "cancelled".equalsIgnoreCase(status)) {
                return ProviderResponse.failed(raw);
            }
            return ProviderResponse.processing(providerPayoutId, null, null, providerPayoutId, raw);
        } catch (ResourceAccessException e) {
            throw new ProviderTimeoutException("Timed out checking RazorpayX payout " + providerPayoutId, e);
        } catch (RestClientResponseException e) {
            throw new ProviderTimeoutException("RazorpayX status check failed for " + providerPayoutId, e);
        }
    }

    @Override
    public ProviderResponse initiateRefund(PaymentRefund refund, PaymentIntent intent) {
        // A completed bank payout cannot be "refunded" by the sender: the money is in the
        // employee's account and only the receiving bank can send it back (a reversal, which
        // arrives as a webhook). Pretending otherwise — as the previous stub did by returning
        // PROCESSING and never resolving — leaves Finance believing money is coming back.
        throw new PaymentProcessingException(
                "RazorpayX payouts cannot be refunded through the API. A settled payout returns only "
                        + "as a bank reversal; recover an incorrect salary payment through an "
                        + "adjustment in the next payroll period instead.");
    }

    @Override
    public PaymentProviderType getProviderType() {
        return PaymentProviderType.RAZORPAY;
    }

    private static String stringValue(Map<?, ?> map, String key) {
        Object value = map == null ? null : map.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }
}
