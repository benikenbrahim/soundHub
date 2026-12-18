package com.soundhub.catalog.application.service;

import com.soundhub.catalog.application.port.in.CreateTrackUseCase;
import com.soundhub.catalog.application.port.out.TrackRepository;
import com.soundhub.catalog.domain.model.Track;

public class CreateTrackService implements CreateTrackUseCase {

    private final TrackRepository trackRepository;

    public CreateTrackService(TrackRepository trackRepository) {
        this.trackRepository = trackRepository;
    }

    @Override
    public Track createTrack(String title) {
        Track track = Track.createDraft(title);
        trackRepository.save(track);
        return track;
    }
}
