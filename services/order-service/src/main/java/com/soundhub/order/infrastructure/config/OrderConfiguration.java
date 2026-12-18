package com.soundhub.order.infrastructure.config;

import com.soundhub.order.application.port.in.CreateOrderUseCase;
import com.soundhub.order.application.port.in.OrderPaymentUseCase;
import com.soundhub.order.application.port.out.OrderPaymentStore;
import com.soundhub.order.application.port.out.OrderRepository;
import com.soundhub.order.application.port.out.TrackCatalog;
import com.soundhub.order.application.service.CreateOrderService;
import com.soundhub.order.application.service.OrderPaymentService;
import com.soundhub.order.infrastructure.adapter.out.catalog.CatalogHttpAdapter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration(proxyBeanMethods = false)
public class OrderConfiguration {

    @Bean
    public OrderPaymentUseCase orderPayments(OrderPaymentStore orders) {
        return new OrderPaymentService(orders);
    }

    @Bean
    public CreateOrderUseCase createOrderUseCase(TrackCatalog catalog, OrderRepository orders) {
        return new CreateOrderService(catalog, orders);
    }

    @Bean
    public TrackCatalog trackCatalog(RestClient.Builder builder,
                                     @Value("${catalog.base-url}") String baseUrl,
                                     @Value("${catalog.connect-timeout}") Duration connectTimeout,
                                     @Value("${catalog.read-timeout}") Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeoutMillis(connectTimeout));
        factory.setReadTimeout(timeoutMillis(readTimeout));
        RestClient client = builder.baseUrl(baseUrl).requestFactory(factory).build();
        return new CatalogHttpAdapter(client);
    }

    private static int timeoutMillis(Duration timeout) {
        // The HTTP client treats zero as an unlimited wait.
        if (timeout.toMillis() < 1) {
            throw new IllegalArgumentException("Catalog timeouts must be at least 1ms.");
        }
        return Math.toIntExact(timeout.toMillis());
    }
}
