package com.soundhub.catalog.application.port.in;

import com.soundhub.catalog.domain.model.Track;

import java.util.List;
import java.util.UUID;

public interface QueryTracksUseCase {

    Track getTrack(UUID id);

    List<Track> searchPublished(TrackSearch search);
}
