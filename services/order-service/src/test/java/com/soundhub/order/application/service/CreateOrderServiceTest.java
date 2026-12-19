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

    @Test
    void acceptsOnlyAfterLookingUpTheRequestedTrack() {
        CreateOrderService service = new CreateOrderService(id -> {
            assertEquals(trackId, id);
            assertTrue(saved.isEmpty());
            return Optional.of(new CatalogTrack(id, Status.PUBLISHED, Classification.PREMIUM));
        }, (order, uid) -> saved.add(order));

        Order order = service.createOrder(trackId, "buyer");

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
                id -> Optional.of(new CatalogTrack(id, status, classification)), (order, uid) -> saved.add(order));

        assertThrows(TrackNotPurchasableException.class, () -> service.createOrder(trackId, "buyer"));
        assertTrue(saved.isEmpty());
    }

    @Test
    void rejectsMissingTracks() {
        CreateOrderService service = new CreateOrderService(id -> Optional.empty(), (order, uid) -> saved.add(order));

        assertThrows(TrackNotFoundException.class, () -> service.createOrder(trackId, "buyer"));
        assertTrue(saved.isEmpty());
    }

    @ParameterizedTest
    @EnumSource(CatalogAccessException.Reason.class)
    void failsWithoutSavingWhenCatalogCannotValidateTheTrack(CatalogAccessException.Reason reason) {
        CreateOrderService service = new CreateOrderService(id -> {
            throw new CatalogAccessException(reason, null);
        }, (order, uid) -> saved.add(order));

        CatalogAccessException error = assertThrows(CatalogAccessException.class,
                () -> service.createOrder(trackId, "buyer"));
        assertEquals(reason, error.reason());
        assertTrue(saved.isEmpty());
    }
}
