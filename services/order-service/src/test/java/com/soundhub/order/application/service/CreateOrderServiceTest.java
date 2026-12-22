package com.soundhub.order.application.service;

import com.soundhub.order.application.port.out.CatalogAccessException;
import com.soundhub.order.domain.exception.TrackNotPurchasableException;
import com.soundhub.order.domain.model.CatalogTrack;
import com.soundhub.order.domain.model.CatalogTrack.Classification;
import com.soundhub.order.domain.model.CatalogTrack.Status;
import com.soundhub.order.domain.model.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CreateOrderServiceTest {

    private final UUID trackId = UUID.randomUUID();
    private final List<Order> saved = new ArrayList<>();

    private Order save(Order order, String uid, UUID key) {
        saved.add(order);
        return order;
    }

    @Test
    void acceptsOnlyAfterLookingUpTheRequestedTrack() {
        CreateOrderService service = new CreateOrderService(id -> {
            assertEquals(trackId, id);
            assertTrue(saved.isEmpty());
            return Optional.of(new CatalogTrack(id, Status.PUBLISHED, Classification.PREMIUM));
        }, this::save);

        Order order = service.createOrder(trackId, "buyer", null);

        assertEquals(List.of(order), saved);
        assertEquals(trackId, order.trackId());
        assertEquals(Order.Status.ACCEPTED, order.status());
        assertNotNull(order.id());
        assertNotNull(order.createdAt());
    }

    @ParameterizedTest
    @CsvSource({"DRAFT, FREE", "DRAFT, PREMIUM", "PUBLISHED, FREE", "ARCHIVED, FREE", "ARCHIVED, PREMIUM"})
    void rejectsIneligibleTracks(Status status, Classification classification) {
        CreateOrderService service = new CreateOrderService(
                id -> Optional.of(new CatalogTrack(id, status, classification)), this::save);

        assertThrows(TrackNotPurchasableException.class, () -> service.createOrder(trackId, "buyer", null));
        assertTrue(saved.isEmpty());
    }

    @Test
    void rejectsMissingTracks() {
        CreateOrderService service = new CreateOrderService(id -> Optional.empty(), this::save);

        assertThrows(TrackNotFoundException.class, () -> service.createOrder(trackId, "buyer", null));
        assertTrue(saved.isEmpty());
    }

    @ParameterizedTest
    @EnumSource(CatalogAccessException.Reason.class)
    void failsWithoutSavingWhenCatalogCannotValidateTheTrack(CatalogAccessException.Reason reason) {
        CreateOrderService service = new CreateOrderService(id -> {
            throw new CatalogAccessException(reason, null);
        }, this::save);

        CatalogAccessException error = assertThrows(CatalogAccessException.class,
                () -> service.createOrder(trackId, "buyer", null));
        assertEquals(reason, error.reason());
        assertTrue(saved.isEmpty());
    }
}
