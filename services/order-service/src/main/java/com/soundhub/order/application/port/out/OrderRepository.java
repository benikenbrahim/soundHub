package com.soundhub.order.application.port.out;

import com.soundhub.order.domain.model.Order;

import java.util.UUID;

public interface OrderRepository {

    Order save(Order order, String ownerUid, UUID checkoutKey);
}
