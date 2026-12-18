package com.soundhub.catalog.application.service;

import com.soundhub.catalog.application.port.in.ManageTracksUseCase;
import com.soundhub.catalog.application.port.in.QueryTracksUseCase;
import com.soundhub.catalog.application.port.in.TrackSearch;
import com.soundhub.catalog.application.port.out.TrackRepository;
import com.soundhub.catalog.domain.model.Track;
import com.soundhub.catalog.domain.model.TrackMetadata;

import java.util.List;
import java.util.UUID;

public class TrackService implements ManageTracksUseCase, QueryTracksUseCase {

    private final TrackRepository repository;

    public TrackService(TrackRepository repository) {
        this.repository = repository;
    }

    @Override
    public Track createTrack(TrackMetadata metadata) {
        return repository.save(Track.createDraft(metadata));
    }

    @Override
    public Track getTrack(UUID id) {
        return repository.findById(id).orElseThrow(() -> new TrackNotFoundException(id));
    }

    @Override
    public Track updateTrack(UUID id, TrackMetadata metadata) {
        return repository.save(getTrack(id).update(metadata));
    }

    @Override
    public Track publishTrack(UUID id) {
        return repository.save(getTrack(id).publish());
    }

    @Override
    public Track unpublishTrack(UUID id) {
        return repository.save(getTrack(id).unpublish());
    }

    @Override
    public Track archiveTrack(UUID id) {
        return repository.save(getTrack(id).archive());
    }

    @Override
    public List<Track> searchPublished(TrackSearch search) {
        return repository.searchPublished(search);
    }
}
