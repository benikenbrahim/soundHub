package com.soundhub.order.application.port.out;

import com.soundhub.messaging.LicenseMessage;
import com.soundhub.order.application.port.in.ArtistSales.Sale;
import com.soundhub.order.domain.model.Order;
import com.soundhub.order.domain.model.PurchaseHistory;
import com.soundhub.order.domain.model.PurchaseSaga;
import com.soundhub.order.domain.model.SagaEvent;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PurchaseStore {
    List<Sale> sales(List<UUID> tracks);
    List<PurchaseHistory> history(String ownerUid);

    Optional<Order> findById(UUID id);
    boolean expired(UUID id);
    PurchaseSaga loadForUpdate(UUID orderId);
    void append(PurchaseSaga saga, SagaEvent event, LicenseMessage nextCommand);
}
