package com.soundhub.order.application.port.in;

import com.soundhub.messaging.PaymentMessage;
import com.soundhub.order.domain.model.Order;

import java.util.Optional;
import java.util.UUID;

public interface OrderPaymentUseCase {

    void recordResult(PaymentMessage result);

    Optional<Order> findOrder(UUID id);
}
