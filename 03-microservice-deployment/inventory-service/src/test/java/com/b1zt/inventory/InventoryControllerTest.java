package com.b1zt.inventory;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class InventoryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private InventoryController controller;

    @Test
    void listsStockLevels() throws Exception {
        mockMvc.perform(get("/api/inventory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sku").value("SKU-CABLE"));
    }

    @Test
    void unknownSkuIsNotFound() throws Exception {
        mockMvc.perform(get("/api/inventory/SKU-NOPE")).andExpect(status().isNotFound());
    }

    @Test
    void reservesWhenStockIsAvailable() throws Exception {
        mockMvc.perform(post("/api/inventory/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku\":\"SKU-KEYBOARD\",\"quantity\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reserved").value(true));
    }

    @Test
    void refusesToReserveMoreThanIsInStock() throws Exception {
        mockMvc.perform(post("/api/inventory/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku\":\"SKU-CABLE\",\"quantity\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reserved").value(false))
                .andExpect(jsonPath("$.reason").value("insufficient stock"));
    }

    @Test
    void rejectsAQuantityBelowOne() throws Exception {
        mockMvc.perform(post("/api/inventory/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku\":\"SKU-KEYBOARD\",\"quantity\":0}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void concurrentReservationsNeverOversell() throws Exception {
        // SKU-LAPTOP starts with 3 units. Ten threads each want one; exactly three may win.
        int attempts = 10;
        try (ExecutorService pool = Executors.newFixedThreadPool(attempts)) {
            var tasks = IntStream.range(0, attempts)
                    .<Callable<Boolean>>mapToObj(i -> () ->
                            controller.reserve(new InventoryController.ReservationRequest("SKU-LAPTOP", 1))
                                    .reserved())
                    .toList();

            long granted = pool.invokeAll(tasks).stream()
                    .filter(future -> {
                        try {
                            return future.get();
                        } catch (Exception e) {
                            throw new IllegalStateException(e);
                        }
                    })
                    .count();

            assertThat(granted).isEqualTo(3);
            assertThat(controller.list().stream()
                    .filter(level -> level.sku().equals("SKU-LAPTOP"))
                    .findFirst().orElseThrow().available()).isZero();
        }
    }
}
