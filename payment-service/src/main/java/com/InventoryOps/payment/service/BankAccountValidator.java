package com.InventoryOps.payment.service;

import com.InventoryOps.payment.exception.PaymentProcessingException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.regex.Pattern;

/**
 * Structural validation of payee bank details before a single rupee is sent to the provider.
 *
 * <p>This is cheap and it matters: a malformed IFSC or an account number with stray spaces is
 * rejected by the bank *after* the payout has been queued, which means a failed salary, a support
 * ticket, and an employee not paid on time. Catching it at the door turns a settlement failure into
 * an immediate, actionable validation error naming the employee.
 *
 * <p>What this deliberately does NOT do is claim the account exists or belongs to the named person —
 * only the bank can answer that (via penny-drop verification). This is format validation, not
 * beneficiary verification.
 */
@Component
public class BankAccountValidator {

    /** RBI IFSC format: 4 alpha bank code, '0', 6 alphanumeric branch code. */
    private static final Pattern IFSC = Pattern.compile("^[A-Z]{4}0[A-Z0-9]{6}$");
    private static final Pattern ACCOUNT_NUMBER = Pattern.compile("^[0-9]{6,20}$");
    private static final Pattern UPI_VPA = Pattern.compile("^[\\w.\\-]{2,256}@[a-zA-Z]{2,64}$");

    public void validateBankDetails(String payeeName, String accountNumber, String ifsc, BigDecimal amount) {
        if (payeeName == null || payeeName.isBlank()) {
            throw new PaymentProcessingException("Payee name is required for a bank payout");
        }
        String normalisedAccount = normaliseAccount(accountNumber);
        if (!ACCOUNT_NUMBER.matcher(normalisedAccount).matches()) {
            throw new PaymentProcessingException(
                    "Invalid bank account number for payee '" + payeeName + "': expected 6-20 digits");
        }
        String normalisedIfsc = normaliseIfsc(ifsc);
        if (!IFSC.matcher(normalisedIfsc).matches()) {
            throw new PaymentProcessingException(
                    "Invalid IFSC '" + ifsc + "' for payee '" + payeeName
                            + "': expected format AAAA0XXXXXX (e.g. HDFC0001234)");
        }
        if (amount == null || amount.signum() <= 0) {
            throw new PaymentProcessingException("Payout amount must be greater than zero for payee '" + payeeName + "'");
        }
    }

    public boolean isValidUpiVpa(String vpa) {
        return vpa != null && UPI_VPA.matcher(vpa.trim()).matches();
    }

    public String normaliseAccount(String accountNumber) {
        return accountNumber == null ? "" : accountNumber.replaceAll("[\\s-]", "");
    }

    public String normaliseIfsc(String ifsc) {
        return ifsc == null ? "" : ifsc.replaceAll("\\s", "").toUpperCase();
    }

    /** Never log a full account number; four trailing digits are enough to identify it in support. */
    public String mask(String accountNumber) {
        String normalised = normaliseAccount(accountNumber);
        if (normalised.length() <= 4) {
            return "****";
        }
        return "****" + normalised.substring(normalised.length() - 4);
    }
}
