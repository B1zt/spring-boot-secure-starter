package com.b1zt.order;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@RestController
@RequestMapping("/api/orders")
@Tag(name = "Orders", description = "Order intake, backed by a stock reservation")
public class OrderController {

    public enum Status {
        CONFIRMED,
        REJECTED
    }

    public record Order(long id, String sku, int quantity, Status status, String detail, Instant createdAt) {
    }

    public record PlaceOrderRequest(@NotBlank String sku, @Min(1) int quantity) {
    }

    private final Map<Long, Order> orders = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();
    private final InventoryClient inventoryClient;

    public OrderController(InventoryClient inventoryClient) {
        this.inventoryClient = inventoryClient;
    }

    @GetMapping
    @Operation(summary = "List every order this instance has taken")
    public List<Order> list() {
        return orders.values().stream().sorted(Comparator.comparingLong(Order::id).reversed()).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Read one order")
    public ResponseEntity<Order> get(@PathVariable long id) {
        Order order = orders.get(id);
        return order == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(order);
    }

    /**
     * Places an order, but only if inventory confirms the reservation first. An unreachable inventory
     * service is reported as 503 rather than being silently treated as a rejection, because "we could
     * not check" and "there is no stock" are different answers.
     */
    @PostMapping
    @Operation(summary = "Place an order; stock is reserved before the order is confirmed")
    public ResponseEntity<Order> place(@Valid @RequestBody PlaceOrderRequest request) {
        var reservation = inventoryClient.reserve(request.sku(), request.quantity());

        if (reservation.isEmpty()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(record(request, Status.REJECTED, "inventory service unavailable"));
        }

        var result = reservation.get();
        if (!result.reserved()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(record(request, Status.REJECTED, result.reason()));
        }

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(record(request, Status.CONFIRMED, "stock reserved"));
    }

    private Order record(PlaceOrderRequest request, Status status, String detail) {
        long id = sequence.incrementAndGet();
        Order order = new Order(id, request.sku(), request.quantity(), status, detail, Instant.now());
        orders.put(id, order);
        return order;
    }
}
