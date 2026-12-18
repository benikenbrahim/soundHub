package com.soundhub.catalog.domain.model;

import com.soundhub.catalog.domain.exception.TrackStateException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

public record Track(UUID id, TrackMetadata metadata, TrackStatus status, Instant createdAt, Long version) {

    public Track {
        Objects.requireNonNull(id);
        Objects.requireNonNull(metadata);
        Objects.requireNonNull(status);
        Objects.requireNonNull(createdAt);
        if (status == TrackStatus.PUBLISHED && (metadata.artist() == null || metadata.genre() == null)) {
            throw new TrackStateException("A published track needs an artist and a genre.");
        }
    }

    public static Track createDraft(String title) {
        return createDraft(new TrackMetadata(title, null, null, null, null));
    }

    public static Track createDraft(TrackMetadata metadata) {
        return new Track(UUID.randomUUID(), metadata, TrackStatus.DRAFT,
                Instant.now().truncatedTo(ChronoUnit.MICROS), null);
    }

    public String title() {
        return metadata.title();
    }

    public Track update(TrackMetadata newMetadata) {
        if (status == TrackStatus.ARCHIVED) {
            throw new TrackStateException("An archived track cannot be edited.");
        }
        return new Track(id, newMetadata, status, createdAt, version);
    }

    public Track publish() {
        if (status != TrackStatus.DRAFT) {
            throw new TrackStateException("Only a draft can be published.");
        }
        return withStatus(TrackStatus.PUBLISHED);
    }

    public Track unpublish() {
        if (status != TrackStatus.PUBLISHED) {
            throw new TrackStateException("Only a published track can be unpublished.");
        }
        return withStatus(TrackStatus.DRAFT);
    }

    public Track archive() {
        if (status == TrackStatus.ARCHIVED) {
            throw new TrackStateException("The track is already archived.");
        }
        return withStatus(TrackStatus.ARCHIVED);
    }

    private Track withStatus(TrackStatus newStatus) {
        return new Track(id, metadata, newStatus, createdAt, version);
    }
}
