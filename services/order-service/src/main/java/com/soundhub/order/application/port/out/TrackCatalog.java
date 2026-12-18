package com.soundhub.order.application.port.out;

import com.soundhub.order.domain.model.CatalogTrack;

import java.util.Optional;
import java.util.UUID;

public interface TrackCatalog {

    Optional<CatalogTrack> findById(UUID trackId);
}
