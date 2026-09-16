package com.example.demo.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    @PostMapping
    public ResponseEntity<Map<String, String>> processPaymentV1() {
        return ResponseEntity.ok()
                .header("Deprecation", "true")
                .header("Sunset", "Wed, 11 Nov 2026 00:00:00 GMT")
                .body(Map.of(
                    "status", "SUCCESS",
                    "message", "Payment processed via Legacy V1 API"
                ));
    }
}