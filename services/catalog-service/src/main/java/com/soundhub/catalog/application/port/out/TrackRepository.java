package com.soundhub.catalog.application.port.out;

import com.soundhub.catalog.application.port.in.TrackSearch;
import com.soundhub.catalog.domain.model.Track;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TrackRepository {

    Track save(Track track);

    Optional<Track> findById(UUID id);

    List<Track> searchPublished(TrackSearch search);
}
