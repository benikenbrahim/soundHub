package com.soundhub.order.application.service;

import com.soundhub.order.application.port.in.CreateOrderUseCase;
import com.soundhub.order.application.port.out.OrderRepository;
import com.soundhub.order.application.port.out.TrackCatalog;
import com.soundhub.order.domain.model.CatalogTrack;
import com.soundhub.order.domain.model.Order;

import java.util.UUID;

public class CreateOrderService implements CreateOrderUseCase {

    private final TrackCatalog catalog;
    private final OrderRepository orders;

    public CreateOrderService(TrackCatalog catalog, OrderRepository orders) {
        this.catalog = catalog;
        this.orders = orders;
    }

    @Override
    public Order createOrder(UUID trackId, String ownerUid, UUID checkoutKey) {
        CatalogTrack track = catalog.findById(trackId)
                .orElseThrow(() -> new TrackNotFoundException(trackId));
        Order order = Order.accept(track);
        return orders.save(order, ownerUid, checkoutKey);
    }
}
