package com.mhkhan.idempotency.payment;

import java.time.Instant;
import java.util.UUID;

public record PaymentResponse(UUID id, long amountMinor, String currency, String reference, String status,
                              Instant createdAt) {

    static PaymentResponse from(Payment p) {
        return new PaymentResponse(p.getId(), p.getAmountMinor(), p.getCurrency(), p.getReference(), p.getStatus(),
                p.getCreatedAt());
    }
}
