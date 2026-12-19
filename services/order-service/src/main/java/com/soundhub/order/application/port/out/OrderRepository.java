package com.soundhub.order.application.port.out;

import com.soundhub.order.domain.model.Order;

public interface OrderRepository {

    void save(Order order, String ownerUid);
}
