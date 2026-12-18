package com.soundhub.order.domain.model;

import java.util.UUID;

public record CatalogTrack(UUID id, Status status, Classification classification) {

    public enum Status { DRAFT, PUBLISHED, ARCHIVED }

    public enum Classification { FREE, PREMIUM }
}
