package com.soundhub.order.domain.model;

import com.soundhub.order.domain.exception.TrackNotPurchasableException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

public record Order(UUID id, UUID trackId, Status status, Instant createdAt) {

    public enum Status { ACCEPTED, PAID, PAYMENT_FAILED }

    public static Order accept(CatalogTrack track) {
        if (track.status() != CatalogTrack.Status.PUBLISHED) {
            throw new TrackNotPurchasableException("Only published tracks can be purchased.");
        }
        if (track.classification() != CatalogTrack.Classification.PREMIUM) {
            throw new TrackNotPurchasableException("Free tracks do not require a purchase.");
        }

        return new Order(UUID.randomUUID(), track.id(), Status.ACCEPTED,
                Instant.now().truncatedTo(ChronoUnit.MICROS));
    }
}
