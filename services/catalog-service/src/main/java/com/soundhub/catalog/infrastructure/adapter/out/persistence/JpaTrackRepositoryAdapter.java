package com.soundhub.catalog.infrastructure.adapter.out.persistence;

import com.soundhub.catalog.application.port.in.TrackSearch;
import com.soundhub.catalog.application.port.out.TrackRepository;
import com.soundhub.catalog.domain.model.Track;
import com.soundhub.catalog.domain.model.TrackStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaTrackRepositoryAdapter implements TrackRepository {

    private final SpringDataTrackRepository repository;

    public JpaTrackRepositoryAdapter(SpringDataTrackRepository repository) {
        this.repository = repository;
    }

    @Override
    public Track save(Track track) {
        return repository.saveAndFlush(new TrackJpaEntity(track)).toDomain();
    }

    @Override
    public Optional<Track> findById(UUID id) {
        return repository.findById(id).map(TrackJpaEntity::toDomain);
    }

    @Override
    public List<Track> searchPublished(TrackSearch search) {
        PageRequest page = PageRequest.of(search.page(), search.size());
        return repository.search(TrackStatus.PUBLISHED, search.query(), search.artist(), search.genre(),
                        search.classification(), page)
                .stream()
                .map(TrackJpaEntity::toDomain)
                .toList();
    }
}
