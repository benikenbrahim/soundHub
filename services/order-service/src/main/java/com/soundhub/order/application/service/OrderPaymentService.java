package com.soundhub.order.application.service;

import com.soundhub.messaging.PaymentMessage;
import com.soundhub.order.application.port.in.OrderPaymentUseCase;
import com.soundhub.order.application.port.out.OrderPaymentStore;
import com.soundhub.order.domain.model.Order;

import java.util.Optional;
import java.util.UUID;

public class OrderPaymentService implements OrderPaymentUseCase {

    private final OrderPaymentStore orders;

    public OrderPaymentService(OrderPaymentStore orders) {
        this.orders = orders;
    }

    @Override
    public void recordResult(PaymentMessage result) {
        Order.Status status = switch (result.type()) {
            case PaymentMessage.SUCCEEDED -> Order.Status.PAID;
            case PaymentMessage.FAILED -> Order.Status.PAYMENT_FAILED;
            default -> throw new IllegalArgumentException("Expected a payment result");
        };
        orders.recordResult(result, status);
    }

    @Override
    public Optional<Order> findOrder(UUID id) {
        return orders.findById(id);
    }
}
