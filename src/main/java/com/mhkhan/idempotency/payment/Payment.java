package com.mhkhan.idempotency.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payments")
public class Payment {

    @Id
    private UUID id;

    @Column(nullable = false)
    private long amountMinor;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, length = 64)
    private String reference;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(nullable = false)
    private Instant createdAt;

    protected Payment() {
    }

    public Payment(UUID id, long amountMinor, String currency, String reference, String status, Instant createdAt) {
        this.id = id;
        this.amountMinor = amountMinor;
        this.currency = currency;
        this.reference = reference;
        this.status = status;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public long getAmountMinor() { return amountMinor; }
    public String getCurrency() { return currency; }
    public String getReference() { return reference; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
