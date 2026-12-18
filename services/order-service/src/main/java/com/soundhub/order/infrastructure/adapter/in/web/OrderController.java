package com.soundhub.order.infrastructure.adapter.in.web;

import com.soundhub.order.application.port.in.CreateOrderUseCase;
import com.soundhub.order.application.port.in.OrderPaymentUseCase;
import com.soundhub.order.domain.model.Order;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final CreateOrderUseCase createOrder;
    private final OrderPaymentUseCase payments;

    public OrderController(CreateOrderUseCase createOrder, OrderPaymentUseCase payments) {
        this.createOrder = createOrder;
        this.payments = payments;
    }

    @GetMapping("/{id}")
    public ResponseEntity<Order> get(@PathVariable UUID id) {
        return ResponseEntity.of(payments.findOrder(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Order create(@Valid @RequestBody CreateOrderRequest request) {
        return createOrder.createOrder(request.trackId());
    }

    public record CreateOrderRequest(@NotNull UUID trackId) {
    }
}
