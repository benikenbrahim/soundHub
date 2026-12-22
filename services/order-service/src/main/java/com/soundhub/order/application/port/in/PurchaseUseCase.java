package com.soundhub.order.application.port.in;

import com.soundhub.messaging.PurchaseMessage;
import com.soundhub.order.domain.model.Order;
import com.soundhub.order.domain.model.PurchaseHistory;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PurchaseUseCase {

    Optional<Order> cancel(UUID id, boolean expired);

    List<PurchaseHistory> history(String ownerUid);

    void recordResult(PurchaseMessage result);

    Optional<Order> findOrder(UUID id);
}
