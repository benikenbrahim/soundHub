package com.soundhub.catalog.application.port.out;

import com.soundhub.catalog.domain.model.Track;

public interface TrackRepository {

    void save(Track track);
}
