package com.InventoryOps.payroll.event;

import com.InventoryOps.payroll.entity.Payslip;
import com.InventoryOps.payroll.enums.PayslipPaymentStatus;
import com.InventoryOps.payroll.repository.PayslipRepository;
import com.InventoryOps.payroll.repository.ProcessedEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentEventConsumerTest {

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @Mock
    private ProcessedEventRepository processedEventRepository;

    @Mock
    private PayslipRepository payslipRepository;

    @InjectMocks
    private PaymentEventConsumer consumer;

    private UUID orgId;

    @BeforeEach
    void setUp() {
        orgId = UUID.randomUUID();
    }

    @Test
    void onMessage_paymentCompleted_updatesPayslipToPaid() throws Exception {
        UUID eventId = UUID.randomUUID();
        EventEnvelope envelope = new EventEnvelope(
                eventId, "PaymentCompleted", 1, orgId, "payment-service",
                Instant.now(), UUID.randomUUID(), "PI-100",
                Map.of("paymentIntentId", "PI-100", "referenceId", "201")
        );

        String json = objectMapper.writeValueAsString(envelope);

        Payslip payslip = Payslip.builder()
                .id(201L)
                .organizationId(orgId)
                .paymentStatus(PayslipPaymentStatus.INITIATED)
                .build();

        when(processedEventRepository.existsById(any())).thenReturn(false);
        when(payslipRepository.findByPaymentIntentId("PI-100")).thenReturn(Optional.of(payslip));

        consumer.onMessage(json);

        assertThat(payslip.getPaymentStatus()).isEqualTo(PayslipPaymentStatus.PAID);
        assertThat(payslip.getPaidAt()).isNotNull();
        verify(payslipRepository).save(payslip);
        verify(processedEventRepository).save(any());
    }

    @Test
    void onMessage_paymentFailed_updatesPayslipToFailed() throws Exception {
        UUID eventId = UUID.randomUUID();
        EventEnvelope envelope = new EventEnvelope(
                eventId, "PaymentFailed", 1, orgId, "payment-service",
                Instant.now(), UUID.randomUUID(), "PI-100",
                Map.of("paymentIntentId", "PI-100", "referenceId", "201", "failureReason", "Invalid IFSC")
        );

        String json = objectMapper.writeValueAsString(envelope);

        Payslip payslip = Payslip.builder()
                .id(201L)
                .organizationId(orgId)
                .paymentStatus(PayslipPaymentStatus.INITIATED)
                .build();

        when(processedEventRepository.existsById(any())).thenReturn(false);
        when(payslipRepository.findByPaymentIntentId("PI-100")).thenReturn(Optional.of(payslip));

        consumer.onMessage(json);

        assertThat(payslip.getPaymentStatus()).isEqualTo(PayslipPaymentStatus.FAILED);
        assertThat(payslip.getPaymentFailureReason()).isEqualTo("Invalid IFSC");
        verify(payslipRepository).save(payslip);
    }
}
