package com.InventoryOps.payment.service.provider;

import com.InventoryOps.payment.enums.PaymentProviderType;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class PaymentProviderFactory {
    private final Map<PaymentProviderType, PaymentProviderAdapter> adapters;

    public PaymentProviderFactory(List<PaymentProviderAdapter> adapterList) {
        this.adapters = adapterList.stream()
            .collect(Collectors.toMap(PaymentProviderAdapter::getProviderType, Function.identity()));
    }

    public PaymentProviderAdapter getAdapter(PaymentProviderType type) {
        PaymentProviderAdapter adapter = adapters.get(type);
        if (adapter == null) {
            throw new IllegalArgumentException("No provider adapter found for type: " + type);
        }
        return adapter;
    }
}
