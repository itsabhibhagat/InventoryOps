package com.company.inventory_service.dto;

import com.company.inventory_service.domain.PurchaseOrder;
import com.company.inventory_service.domain.enums.PurchaseOrderStatus;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PurchaseOrderDtosTest {

    private PurchaseOrder po(PurchaseOrderStatus status, LocalDate expectedDeliveryDate) {
        PurchaseOrder po = new PurchaseOrder();
        po.setStatus(status);
        po.setExpectedDeliveryDate(expectedDeliveryDate);
        return po;
    }

    @Test
    void submittedPastExpectedDate_isOverdue() {
        var response = PurchaseOrderDtos.Response.from(
                po(PurchaseOrderStatus.SUBMITTED, LocalDate.now().minusDays(3)), List.of());
        assertThat(response.overdue()).isTrue();
    }

    @Test
    void partiallyReceivedPastExpectedDate_isOverdue() {
        var response = PurchaseOrderDtos.Response.from(
                po(PurchaseOrderStatus.PARTIALLY_RECEIVED, LocalDate.now().minusDays(1)), List.of());
        assertThat(response.overdue()).isTrue();
    }

    @Test
    void submittedWithFutureExpectedDate_isNotOverdue() {
        var response = PurchaseOrderDtos.Response.from(
                po(PurchaseOrderStatus.SUBMITTED, LocalDate.now().plusDays(3)), List.of());
        assertThat(response.overdue()).isFalse();
    }

    @Test
    void noExpectedDeliveryDate_isNeverOverdue() {
        var response = PurchaseOrderDtos.Response.from(
                po(PurchaseOrderStatus.SUBMITTED, null), List.of());
        assertThat(response.overdue()).isFalse();
    }

    @Test
    void receivedPastExpectedDate_isNotOverdue() {
        // Already fulfilled — a late delivery that already arrived isn't a live exception anymore.
        var response = PurchaseOrderDtos.Response.from(
                po(PurchaseOrderStatus.RECEIVED, LocalDate.now().minusDays(10)), List.of());
        assertThat(response.overdue()).isFalse();
    }

    @Test
    void cancelledPastExpectedDate_isNotOverdue() {
        var response = PurchaseOrderDtos.Response.from(
                po(PurchaseOrderStatus.CANCELLED, LocalDate.now().minusDays(10)), List.of());
        assertThat(response.overdue()).isFalse();
    }
}
