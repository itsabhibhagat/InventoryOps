package com.InventoryOps.payment.config;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

@Configuration
@Getter
public class RazorpayConfig {
    @Value("${app.razorpay.key-id:}") private String keyId;
    @Value("${app.razorpay.key-secret:}") private String keySecret;
    @Value("${app.razorpay.webhook-secret:}") private String webhookSecret;
    @Value("${app.razorpay.account-number:}") private String accountNumber;
    @Value("${app.razorpay.default-payout-mode:NEFT}") private String defaultPayoutMode;
    @Value("${app.razorpay.live-mode:false}") private boolean liveMode;
    
    public String getBaseUrl() {
        return "https://api.razorpay.com/v1";
    }
}
