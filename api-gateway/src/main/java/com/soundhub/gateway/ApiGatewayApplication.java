package com.soundhub.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.gateway.config.HttpClientCustomizer;
import org.springframework.context.annotation.Bean;

import java.time.Duration;

@SpringBootApplication
public class ApiGatewayApplication {

    // Docker may assign a different address when a service restarts.
    @Bean
    HttpClientCustomizer serviceAddressCache() {
        return client -> client.resolver(dns -> dns.cacheMaxTimeToLive(Duration.ofSeconds(2)));
    }

    public static void main(String[] args) {
        SpringApplication.run(ApiGatewayApplication.class, args);
    }
}
