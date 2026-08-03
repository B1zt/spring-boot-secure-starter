package com.b1zt.order;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Exercises the call to the inventory service against a stubbed HTTP endpoint, including the failure
 * cases, which is where the interesting behaviour is.
 */
class InventoryClientTest {

    private static final String BASE_URL = "http://inventory-service:8082";

    private MockRestServiceServer server;
    private InventoryClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new InventoryClient(builder, new OrderProperties(BASE_URL, Duration.ofSeconds(1)));
    }

    @Test
    void returnsTheReservationWhenInventoryConfirmsIt() {
        server.expect(requestTo(BASE_URL + "/api/inventory/reservations"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(jsonPath("$.sku").value("SKU-KEYBOARD"))
                .andExpect(jsonPath("$.quantity").value(2))
                .andRespond(withSuccess("""
                        {"sku":"SKU-KEYBOARD","quantity":2,"reserved":true,"reason":"reserved"}
                        """, MediaType.APPLICATION_JSON));

        var result = client.reserve("SKU-KEYBOARD", 2);

        assertThat(result).isPresent();
        assertThat(result.get().reserved()).isTrue();
        server.verify();
    }

    @Test
    void passesThroughARefusalWithItsReason() {
        server.expect(requestTo(BASE_URL + "/api/inventory/reservations"))
                .andRespond(withSuccess("""
                        {"sku":"SKU-CABLE","quantity":1,"reserved":false,"reason":"insufficient stock"}
                        """, MediaType.APPLICATION_JSON));

        var result = client.reserve("SKU-CABLE", 1);

        assertThat(result).isPresent();
        assertThat(result.get().reserved()).isFalse();
        assertThat(result.get().reason()).isEqualTo("insufficient stock");
    }

    @Test
    void reportsAnEmptyResultWhenInventoryReturnsAServerError() {
        server.expect(requestTo(BASE_URL + "/api/inventory/reservations")).andRespond(withServerError());

        // Empty means "could not check", which the controller turns into a 503 rather than a rejection.
        assertThat(client.reserve("SKU-KEYBOARD", 1)).isEmpty();
    }

    @Test
    void reportsAnEmptyResultWhenInventoryReturnsGarbage() {
        server.expect(requestTo(BASE_URL + "/api/inventory/reservations"))
                .andRespond(withStatus(HttpStatus.OK)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("not json at all"));

        assertThat(client.reserve("SKU-KEYBOARD", 1)).isEmpty();
    }
}
