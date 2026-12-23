package com.mhkhan.idempotency.payment;

import java.util.UUID;

public class PaymentNotFoundException extends RuntimeException {

    public PaymentNotFoundException(UUID id) {
        super("No payment with id " + id);
    }
}
