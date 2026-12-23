package com.mhkhan.idempotency.payment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** A payment instruction. The amount is in minor units (pence, cents) so that no rounding is involved. */
public record CreatePaymentRequest(
        @Positive long amountMinor,
        @NotBlank @Pattern(regexp = "[A-Z]{3}", message = "must be a three-letter ISO 4217 code") String currency,
        @NotBlank @Size(max = 64) String reference) {
}
