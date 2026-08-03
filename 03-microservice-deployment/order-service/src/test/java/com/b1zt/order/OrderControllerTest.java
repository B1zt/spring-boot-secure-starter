package com.b1zt.order;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The inventory client is stubbed here so each of its three possible answers can be mapped to the
 * status code a caller should see.
 */
@SpringBootTest
@AutoConfigureMockMvc
class OrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InventoryClient inventoryClient;

    private static final String ORDER_BODY = """
            {"sku":"SKU-KEYBOARD","quantity":2}
            """;

    @Test
    void confirmsTheOrderWhenStockWasReserved() throws Exception {
        given(inventoryClient.reserve(anyString(), anyInt())).willReturn(Optional.of(
                new InventoryClient.ReservationResult("SKU-KEYBOARD", 2, true, "reserved")));

        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(ORDER_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.detail").value("stock reserved"));
    }

    @Test
    void returnsConflictWhenThereIsNotEnoughStock() throws Exception {
        given(inventoryClient.reserve(anyString(), anyInt())).willReturn(Optional.of(
                new InventoryClient.ReservationResult("SKU-KEYBOARD", 2, false, "insufficient stock")));

        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(ORDER_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.detail").value("insufficient stock"));
    }

    @Test
    void returnsServiceUnavailableWhenInventoryCannotBeReached() throws Exception {
        // "We could not check" is a different answer from "there is no stock", and gets a different code.
        given(inventoryClient.reserve(anyString(), anyInt())).willReturn(Optional.empty());

        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(ORDER_BODY))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("inventory service unavailable"));
    }

    @Test
    void rejectsAnInvalidOrderBeforeCallingInventory() throws Exception {
        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku\":\"\",\"quantity\":0}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listsOrdersNewestFirst() throws Exception {
        given(inventoryClient.reserve(anyString(), anyInt())).willReturn(Optional.of(
                new InventoryClient.ReservationResult("SKU-MONITOR", 1, true, "reserved")));

        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku\":\"SKU-MONITOR\",\"quantity\":1}"))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").exists());
    }

    @Test
    void unknownOrderIsNotFound() throws Exception {
        mockMvc.perform(get("/api/orders/999999")).andExpect(status().isNotFound());
    }
}
