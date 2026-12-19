package com.soundhub.order.infrastructure.adapter.in.web;

import com.soundhub.access.ServiceAccess;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestHeader;
import com.soundhub.order.application.port.in.CreateOrderUseCase;
import com.soundhub.order.application.port.in.PurchaseUseCase;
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

    private final ServiceAccess access;
    private final CreateOrderUseCase createOrder;
    private final PurchaseUseCase purchases;

    public OrderController(ServiceAccess access, CreateOrderUseCase createOrder, PurchaseUseCase purchases) {
        this.access = access;
        this.createOrder = createOrder;
        this.purchases = purchases;
    }

    @GetMapping("/{id}")
    public ResponseEntity<Order> get(@PathVariable UUID id) {
        return ResponseEntity.of(purchases.findOrder(id));
    }

    @PostMapping("/{id}/cancel")
    @Transactional
    public ResponseEntity<Order> cancel(@PathVariable UUID id) {
        var result = purchases.cancel(id, false);
        if (result.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        Order order = result.get();
        return switch (order.status()) {
            case CANCELLED -> ResponseEntity.ok(order);
            case CANCELLING, PAYMENT_FAILED, LICENSE_FAILED -> ResponseEntity.accepted().body(order);
            default -> ResponseEntity.status(HttpStatus.CONFLICT).body(order);
        };
    }

    @PostMapping
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public Order create(@RequestHeader("X-SoundHub-Uid") String uid, @Valid @RequestBody CreateOrderRequest request) {
        Order order = createOrder.createOrder(request.trackId());
        access.assignOwner(order.id(), uid);
        return order;
    }

    public record CreateOrderRequest(@NotNull UUID trackId) {
    }
}
