package com.InventoryOps.payment.service;

import org.springframework.stereotype.Component;

import java.util.Random;

@Component
public class PaymentIdGenerator {
    private final Random random = new Random();

    public String generatePaymentIntentId() {
        return "PAY-" + System.currentTimeMillis() + String.format("%04d", random.nextInt(10000));
    }

    public String generateTransactionId() {
        return "TXN-" + System.currentTimeMillis() + String.format("%04d", random.nextInt(10000));
    }

    public String generateBatchId() {
        return "BATCH-" + System.currentTimeMillis() + String.format("%04d", random.nextInt(10000));
    }

    public String generateRefundId() {
        return "RFD-" + System.currentTimeMillis() + String.format("%04d", random.nextInt(10000));
    }
}
