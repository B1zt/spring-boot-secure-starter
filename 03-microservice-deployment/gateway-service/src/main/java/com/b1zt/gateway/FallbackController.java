package com.b1zt.gateway;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

/**
 * Where the circuit breaker sends traffic when a downstream service is failing. Returning a clear 503
 * beats letting callers hang on a service that is already known to be down.
 */
@RestController
public class FallbackController {

    @RequestMapping("/fallback/orders")
    public ResponseEntity<Map<String, Object>> orders() {
        return unavailable("order-service");
    }

    @RequestMapping("/fallback/inventory")
    public ResponseEntity<Map<String, Object>> inventory() {
        return unavailable("inventory-service");
    }

    private ResponseEntity<Map<String, Object>> unavailable(String service) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                "timestamp", Instant.now().toString(),
                "status", 503,
                "service", service,
                "message", service + " is not responding. The circuit breaker is open."));
    }
}
