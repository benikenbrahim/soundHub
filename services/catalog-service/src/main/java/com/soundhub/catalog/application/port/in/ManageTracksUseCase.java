package com.soundhub.catalog.application.port.in;

import com.soundhub.catalog.domain.model.Track;
import com.soundhub.catalog.domain.model.TrackMetadata;

import java.util.UUID;

public interface ManageTracksUseCase {

    Track createTrack(TrackMetadata metadata);

    Track updateTrack(UUID id, TrackMetadata metadata);

    Track publishTrack(UUID id);

    Track unpublishTrack(UUID id);

    Track archiveTrack(UUID id);
}
