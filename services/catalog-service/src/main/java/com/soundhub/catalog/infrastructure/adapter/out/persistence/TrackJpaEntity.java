package com.soundhub.catalog.infrastructure.adapter.out.persistence;

import com.soundhub.catalog.domain.model.Track;
import com.soundhub.catalog.domain.model.TrackClassification;
import com.soundhub.catalog.domain.model.TrackMetadata;
import com.soundhub.catalog.domain.model.TrackStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "tracks")
public class TrackJpaEntity {

    @Id
    private UUID id;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(length = 200)
    private String artist;

    @Column(length = 100)
    private String genre;

    @Column(length = 2000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TrackClassification classification;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TrackStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private Long version;

    protected TrackJpaEntity() {
    }

    TrackJpaEntity(Track track) {
        id = track.id();
        title = track.title();
        artist = track.metadata().artist();
        genre = track.metadata().genre();
        description = track.metadata().description();
        classification = track.metadata().classification();
        status = track.status();
        createdAt = track.createdAt();
        version = track.version();
    }

    Track toDomain() {
        TrackMetadata metadata = new TrackMetadata(title, artist, genre, description, classification);
        return new Track(id, metadata, status, createdAt, version);
    }
}
