package com.soundhub.catalog.infrastructure.adapter.out.persistence;

import com.soundhub.catalog.application.port.out.TrackRepository;
import com.soundhub.catalog.domain.model.Track;
import org.springframework.stereotype.Repository;

@Repository
public class JpaTrackRepositoryAdapter implements TrackRepository {

    private final SpringDataTrackRepository repository;

    public JpaTrackRepositoryAdapter(SpringDataTrackRepository repository) {
        this.repository = repository;
    }

    @Override
    public void save(Track track) {
        TrackJpaEntity entity = new TrackJpaEntity(track.id(), track.title(), track.status(), track.createdAt());
        repository.save(entity);
    }
}
