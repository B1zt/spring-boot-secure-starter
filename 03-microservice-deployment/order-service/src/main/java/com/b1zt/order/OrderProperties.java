package com.b1zt.order;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "app.order")
public record OrderProperties(
        @NotBlank String inventoryBaseUrl,
        Duration inventoryTimeout) {

    public OrderProperties {
        if (inventoryTimeout == null) {
            inventoryTimeout = Duration.ofSeconds(2);
        }
    }
}
