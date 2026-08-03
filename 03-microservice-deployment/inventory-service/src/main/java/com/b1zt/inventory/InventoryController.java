package com.b1zt.inventory;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/inventory")
@Tag(name = "Inventory", description = "Stock levels and reservations")
public class InventoryController {

    public record StockLevel(String sku, int available) {
    }

    public record ReservationRequest(@NotBlank String sku, @Min(1) int quantity) {
    }

    public record ReservationResult(String sku, int quantity, boolean reserved, String reason) {
    }

    private final Map<String, Integer> stock = new ConcurrentHashMap<>(Map.of(
            "SKU-KEYBOARD", 24,
            "SKU-MONITOR", 8,
            "SKU-LAPTOP", 3,
            "SKU-CABLE", 0));

    @GetMapping
    @Operation(summary = "List every stock level")
    public List<StockLevel> list() {
        return stock.entrySet().stream()
                .map(entry -> new StockLevel(entry.getKey(), entry.getValue()))
                .sorted((a, b) -> a.sku().compareTo(b.sku()))
                .toList();
    }

    @GetMapping("/{sku}")
    @Operation(summary = "Read one stock level")
    public ResponseEntity<StockLevel> get(@PathVariable String sku) {
        Integer available = stock.get(sku);
        return available == null
                ? ResponseEntity.notFound().build()
                : ResponseEntity.ok(new StockLevel(sku, available));
    }

    /**
     * Reserves units atomically. {@code computeIfPresent} is what makes two concurrent reservations for
     * the last unit resolve to one winner rather than both succeeding.
     */
    @PostMapping("/reservations")
    @Operation(summary = "Reserve units for an order")
    public ReservationResult reserve(@Valid @RequestBody ReservationRequest request) {
        if (!stock.containsKey(request.sku())) {
            return new ReservationResult(request.sku(), request.quantity(), false, "unknown sku");
        }

        boolean[] reserved = {false};
        stock.computeIfPresent(request.sku(), (sku, available) -> {
            if (available >= request.quantity()) {
                reserved[0] = true;
                return available - request.quantity();
            }
            return available;
        });

        return reserved[0]
                ? new ReservationResult(request.sku(), request.quantity(), true, "reserved")
                : new ReservationResult(request.sku(), request.quantity(), false, "insufficient stock");
    }
}
