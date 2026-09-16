package com.example.demo.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/v2/payments")
public class PaymentControllerV2 {

    @PostMapping
    public ResponseEntity<Map<String, Object>> processPaymentV2() {
        return ResponseEntity.ok(Map.of(
            "transactionId", "TXN-" + System.currentTimeMillis(),
            "status", "COMPLETED",
            "currency", "GBP",
            "timestamp", Instant.now().toString(),
            "apiVersion", "v2"
        ));
    }
}
