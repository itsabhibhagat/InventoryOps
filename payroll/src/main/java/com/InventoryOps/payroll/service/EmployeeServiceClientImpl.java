package com.InventoryOps.payroll.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.Map;

@Service
@Slf4j
public class EmployeeServiceClientImpl implements EmployeeServiceClient {

    private final RestClient restClient;
    private final String employeeServiceUrl;

    public EmployeeServiceClientImpl(
            RestClient.Builder restClientBuilder,
            @Value("${app.employee-service-url:http://localhost:8081}") String employeeServiceUrl) {
        this.restClient = restClientBuilder.build();
        this.employeeServiceUrl = employeeServiceUrl;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> getEmployeeInternal(String employeeId) {
        log.info("Fetching employee from Employee Service: {}", employeeId);
        try {
            return restClient.get()
                    .uri(employeeServiceUrl + "/internal/v1/employees/{employeeId}", employeeId)
                    .retrieve()
                    .body(Map.class);
        } catch (Exception e) {
            log.error("Failed to fetch employee from Employee Service: {}", employeeId, e);
            throw new RuntimeException("Failed to fetch employee: " + employeeId, e);
        }
    }
}
