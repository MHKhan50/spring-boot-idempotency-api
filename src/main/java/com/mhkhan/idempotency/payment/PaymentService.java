package com.mhkhan.idempotency.payment;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

@Service
public class PaymentService {

    private final PaymentRepository payments;
    private final Clock clock;

    public PaymentService(PaymentRepository payments, Clock clock) {
        this.payments = payments;
        this.clock = clock;
    }

    @Transactional
    public PaymentResponse create(CreatePaymentRequest request) {
        Payment payment = new Payment(UUID.randomUUID(), request.amountMinor(), request.currency(),
                request.reference(), "ACCEPTED", clock.instant());
        return PaymentResponse.from(payments.save(payment));
    }

    @Transactional(readOnly = true)
    public PaymentResponse get(UUID id) {
        return payments.findById(id).map(PaymentResponse::from).orElseThrow(() -> new PaymentNotFoundException(id));
    }
}
