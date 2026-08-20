package com.InventoryOps.employees.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.client.RestClient;
import java.util.HashMap;
import java.util.Map;

@Component
@Slf4j
public class EventForwarderListener {

    private final RestClient restClient;
    private final String payrollServiceUrl;

    public EventForwarderListener(
            RestClient.Builder restClientBuilder,
            @Value("${app.payroll-service-url:http://localhost:8082}") String payrollServiceUrl) {
        this.restClient = restClientBuilder.build();
        this.payrollServiceUrl = payrollServiceUrl;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onEmployeeCreated(EmployeeCreatedEvent event) {
        log.info("Forwarding EmployeeCreatedEvent for: {}", event.getEmployeeId());
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("employeeId", event.getEmployeeId());
            payload.put("firstName", nullSafe(event.getFirstName()));
            payload.put("lastName", nullSafe(event.getLastName()));
            payload.put("department", nullSafe(event.getDepartment()));
            payload.put("designation", nullSafe(event.getJobTitle()));
            payload.put("workLocation", nullSafe(event.getWorkLocation()));
            payload.put("joiningDate", nullSafe(event.getJoiningDate()));
            payload.put("panNumber", nullSafe(event.getPanCardNumber()));
            payload.put("pfNumber", nullSafe(event.getPfNumber()));
            payload.put("pfUan", nullSafe(event.getPfUan()));
            payload.put("bankAccountNumber", nullSafe(event.getBankAccountNumber()));
            payload.put("bankName", nullSafe(event.getBankName()));
            payload.put("ifscCode", nullSafe(event.getIfscCode()));

            restClient.post()
                    .uri(payrollServiceUrl + "/internal/v1/events/employee-created")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
            log.info("Successfully forwarded EmployeeCreatedEvent for: {}", event.getEmployeeId());
        } catch (Exception e) {
            log.error("Failed to forward EmployeeCreatedEvent for: {}", event.getEmployeeId(), e);
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onEmployeeUpdated(EmployeeUpdatedEvent event) {
        log.info("Forwarding EmployeeUpdatedEvent for: {}", event.getEmployeeId());
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("employeeId", event.getEmployeeId());
            payload.put("firstName", nullSafe(event.getFirstName()));
            payload.put("lastName", nullSafe(event.getLastName()));
            payload.put("department", nullSafe(event.getDepartment()));
            payload.put("designation", nullSafe(event.getJobTitle()));
            payload.put("workLocation", nullSafe(event.getWorkLocation()));
            payload.put("joiningDate", nullSafe(event.getJoiningDate()));
            payload.put("panNumber", nullSafe(event.getPanCardNumber()));
            payload.put("pfNumber", nullSafe(event.getPfNumber()));
            payload.put("pfUan", nullSafe(event.getPfUan()));
            payload.put("bankAccountNumber", nullSafe(event.getBankAccountNumber()));
            payload.put("bankName", nullSafe(event.getBankName()));
            payload.put("ifscCode", nullSafe(event.getIfscCode()));

            restClient.post()
                    .uri(payrollServiceUrl + "/internal/v1/events/employee-updated")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
            log.info("Successfully forwarded EmployeeUpdatedEvent for: {}", event.getEmployeeId());
        } catch (Exception e) {
            log.error("Failed to forward EmployeeUpdatedEvent for: {}", event.getEmployeeId(), e);
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onEmployeeDeactivated(EmployeeDeactivatedEvent event) {
        log.info("Forwarding EmployeeDeactivatedEvent for: {}", event.getEmployeeId());
        try {
            restClient.post()
                    .uri(payrollServiceUrl + "/internal/v1/events/employee-deactivated")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "employeeId", event.getEmployeeId(),
                            "deactivationDate", event.getDeactivationDate().toString()
                    ))
                    .retrieve()
                    .toBodilessEntity();
            log.info("Successfully forwarded EmployeeDeactivatedEvent for: {}", event.getEmployeeId());
        } catch (Exception e) {
            log.error("Failed to forward EmployeeDeactivatedEvent for: {}", event.getEmployeeId(), e);
        }
    }

    private String nullSafe(Object value) {
        return value != null ? value.toString() : "";
    }
}
