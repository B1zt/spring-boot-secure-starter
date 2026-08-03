package com.b1zt.order;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Optional;

/**
 * Talks to the inventory service. The base URL comes from configuration, which is what lets the same
 * image run against localhost in Compose and against a cluster DNS name in Kubernetes.
 *
 * <p>A call that fails is reported as an empty result rather than an exception escaping into the
 * controller, so a dependency being down turns into a clear 503 instead of a stack trace.
 */
@Component
public class InventoryClient {

    private static final Logger log = LoggerFactory.getLogger(InventoryClient.class);

    public record ReservationRequest(String sku, int quantity) {
    }

    public record ReservationResult(String sku, int quantity, boolean reserved, String reason) {
    }

    private final RestClient restClient;

    public InventoryClient(RestClient.Builder builder, OrderProperties properties) {
        this.restClient = builder.baseUrl(properties.inventoryBaseUrl()).build();
    }

    public Optional<ReservationResult> reserve(String sku, int quantity) {
        try {
            return Optional.ofNullable(restClient.post()
                    .uri("/api/inventory/reservations")
                    .body(new ReservationRequest(sku, quantity))
                    .retrieve()
                    .body(ReservationResult.class));
        } catch (RestClientException ex) {
            log.warn("Inventory reservation for {} x{} failed: {}", sku, quantity, ex.getMessage());
            return Optional.empty();
        }
    }
}
