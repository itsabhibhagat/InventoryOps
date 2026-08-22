package com.company.inventory_service.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;

/**
 * Read-only, read-through call into Payroll to snapshot an employee's labor rate at the moment of
 * ActivityLabor entry (architecture doc Section 20). Never called synchronously from a hot path
 * other than this explicit "read current attribute" case (Section 16 sync/async table).
 *
 * <p>Points at Payroll, not Employee Service — Section 20's own wording says "pulled from Employee
 * Service," but Employee Service holds no salary data at all (Section 12: HR profile only);
 * Payroll owns {@code SalaryStructure} (Section 13), so that's the real source of truth here.
 *
 * <p>{@code employeeId} is Payroll/Employee Service's own business code ({@code EMP-1001}), not a
 * UUID — this service's employee-referencing fields ({@code ActivityLabor.employeeId} etc.) were
 * switched to match that ID space, so this call now actually resolves real employees.
 */
@Component
public class PayrollServiceClient {

    private static final Logger log = LoggerFactory.getLogger(PayrollServiceClient.class);

    private final RestClient restClient;

    public PayrollServiceClient(RestClient.Builder builder,
                                 @Value("${app.payroll-service.base-url}") String baseUrl,
                                 @Value("${app.payroll-service.internal-service-token}") String internalToken,
                                 @Value("${app.payroll-service.connect-timeout-ms:2000}") long connectTimeoutMs,
                                 @Value("${app.payroll-service.read-timeout-ms:3000}") long readTimeoutMs) {
        ClientHttpRequestFactorySettings settings = ClientHttpRequestFactorySettings.defaults()
                .withConnectTimeout(Duration.ofMillis(connectTimeoutMs))
                .withReadTimeout(Duration.ofMillis(readTimeoutMs));
        this.restClient = builder
                .baseUrl(baseUrl)
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings))
                .defaultHeader("Authorization", "Bearer " + internalToken)
                .build();
    }

    /** Falls back to zero (with a warning) if Payroll is unreachable or has no rate for this employee, rather than blocking labor entry. */
    public BigDecimal getCurrentLaborRate(String employeeId) {
        try {
            EmployeeRateResponse response = restClient.get()
                    .uri("/internal/v1/employees/{id}/labor-rate", employeeId)
                    .retrieve()
                    .body(EmployeeRateResponse.class);
            return response == null || response.hourlyRate() == null ? BigDecimal.ZERO : response.hourlyRate();
        } catch (Exception e) {
            log.warn("Failed to resolve labor rate for employee {}: {}", employeeId, e.getMessage());
            return BigDecimal.ZERO;
        }
    }
}
