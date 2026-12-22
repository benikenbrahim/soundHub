package com.soundhub.order.application.port.in;

import com.soundhub.order.domain.model.Order;

import java.util.UUID;

public interface CreateOrderUseCase {

    Order createOrder(UUID trackId, String ownerUid, UUID checkoutKey);
}
