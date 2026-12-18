package com.soundhub.order.application.port.out;

import com.soundhub.messaging.PaymentMessage;
import com.soundhub.order.domain.model.Order;

import java.util.Optional;
import java.util.UUID;

public interface OrderPaymentStore {

    void recordResult(PaymentMessage result, Order.Status status);

    Optional<Order> findById(UUID id);
}
