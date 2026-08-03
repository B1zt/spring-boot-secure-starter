package com.b1zt.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that the gateway is wired the way the configuration says, and that a request to a route whose
 * backend does not exist comes back as the circuit breaker fallback rather than hanging or leaking a
 * stack trace.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayRoutingTest {

    @DynamicPropertySource
    static void pointRoutesAtNothing(DynamicPropertyRegistry registry) {
        // Port 1 is not listening, so the downstream call fails immediately and the fallback is used.
        registry.add("ORDER_SERVICE_URI", () -> "http://127.0.0.1:1");
        registry.add("INVENTORY_SERVICE_URI", () -> "http://127.0.0.1:1");
    }

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private RouteLocator routeLocator;

    @Test
    void bothRoutesAreConfigured() {
        List<String> routeIds = routeLocator.getRoutes()
                .map(route -> route.getId())
                .collectList()
                .block();

        assertThat(routeIds).contains("order-service", "inventory-service");
    }

    @Test
    void orderRouteFallsBackWhenTheBackendIsDown() {
        webTestClient.get().uri("/api/orders")
                .exchange()
                .expectStatus().isEqualTo(503)
                .expectBody()
                .jsonPath("$.service").isEqualTo("order-service");
    }

    @Test
    void inventoryRouteFallsBackWhenTheBackendIsDown() {
        webTestClient.get().uri("/api/inventory")
                .exchange()
                .expectStatus().isEqualTo(503)
                .expectBody()
                .jsonPath("$.service").isEqualTo("inventory-service");
    }

    @Test
    void anUnroutedPathIsNotFound() {
        webTestClient.get().uri("/api/nothing-here").exchange().expectStatus().isNotFound();
    }

    @Test
    void readinessProbeIsExposedForKubernetes() {
        webTestClient.get().uri("/actuator/health/readiness").exchange().expectStatus().isOk();
    }
}
