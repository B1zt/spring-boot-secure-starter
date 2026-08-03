package com.b1zt.order;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;

@Configuration
@EnableConfigurationProperties(OrderProperties.class)
public class OrderConfig {

    /**
     * A timeout is not optional in a service that calls another service. Without one, a slow dependency
     * ties up request threads here until this service falls over as well.
     */
    @Bean
    RestClient.Builder restClientBuilder(OrderProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.inventoryTimeout())
                .build();

        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.inventoryTimeout());

        return RestClient.builder().requestFactory(requestFactory);
    }
}
