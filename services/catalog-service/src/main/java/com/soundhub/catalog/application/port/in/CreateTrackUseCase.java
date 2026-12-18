package com.soundhub.catalog.application.port.in;

import com.soundhub.catalog.domain.model.Track;

public interface CreateTrackUseCase {

    Track createTrack(String title);
}
