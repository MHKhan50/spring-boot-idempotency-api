package com.example.demo.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/payments")
public class PaymentController {

    @PostMapping
    public ResponseEntity<Map<String, String>> processPayment() {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("status", "SUCCESS", "transactionId", "TXN-998877"));
    }

    // Testing ke liye jaan-boojh kar exception throw karne wala endpoint
    @GetMapping("/test-error")
    public String triggerError() {
        throw new RuntimeException("Companies House System Error Test!");
    }
}