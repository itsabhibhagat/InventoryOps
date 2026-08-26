package com.InventoryOps.payment.service.provider;

/**
 * The provider call may or may not have moved money — a timeout, a connection reset, or a response
 * we could not read.
 *
 * <p>This is deliberately a distinct exception from "the provider said no". The difference decides
 * whether it is safe to retry: a rejected payout can be retried freely, an unknown one absolutely
 * cannot, and collapsing the two into a generic failure is how duplicate salary payments happen.
 */
public class ProviderTimeoutException extends RuntimeException {
    public ProviderTimeoutException(String message, Throwable cause) {
        super(message, cause);
    }
}
