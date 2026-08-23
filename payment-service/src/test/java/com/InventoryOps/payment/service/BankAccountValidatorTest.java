package com.InventoryOps.payment.service;

import com.InventoryOps.payment.exception.PaymentProcessingException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BankAccountValidatorTest {

    private BankAccountValidator validator;

    @BeforeEach
    void setUp() {
        validator = new BankAccountValidator();
    }

    @Test
    void validateBankDetails_validDetails_success() {
        validator.validateBankDetails("Rahul Sharma", "50100123456789", "HDFC0001234", BigDecimal.valueOf(50000));
    }

    @Test
    void validateBankDetails_missingName_throwsException() {
        assertThatThrownBy(() -> validator.validateBankDetails("", "50100123456789", "HDFC0001234", BigDecimal.valueOf(50000)))
                .isInstanceOf(PaymentProcessingException.class)
                .hasMessageContaining("Payee name is required");
    }

    @Test
    void validateBankDetails_invalidAccountFormat_throwsException() {
        assertThatThrownBy(() -> validator.validateBankDetails("Rahul Sharma", "123", "HDFC0001234", BigDecimal.valueOf(50000)))
                .isInstanceOf(PaymentProcessingException.class)
                .hasMessageContaining("Invalid bank account number");
    }

    @Test
    void validateBankDetails_invalidIfscFormat_throwsException() {
        assertThatThrownBy(() -> validator.validateBankDetails("Rahul Sharma", "50100123456789", "INVALID_IFSC", BigDecimal.valueOf(50000)))
                .isInstanceOf(PaymentProcessingException.class)
                .hasMessageContaining("Invalid IFSC");
    }

    @Test
    void validateBankDetails_invalidAmount_throwsException() {
        assertThatThrownBy(() -> validator.validateBankDetails("Rahul Sharma", "50100123456789", "HDFC0001234", BigDecimal.ZERO))
                .isInstanceOf(PaymentProcessingException.class)
                .hasMessageContaining("Payout amount must be greater than zero");
    }

    @ParameterizedTest
    @ValueSource(strings = {"user@upi", "rahul.sharma@okaxis", "emp-101@icici"})
    void isValidUpiVpa_validFormats_returnsTrue(String vpa) {
        assertThat(validator.isValidUpiVpa(vpa)).isTrue();
    }

    @Test
    void mask_masksAccountNumberCorrectly() {
        assertThat(validator.mask("50100123456789")).isEqualTo("****6789");
        assertThat(validator.mask("123")).isEqualTo("****");
    }
}
