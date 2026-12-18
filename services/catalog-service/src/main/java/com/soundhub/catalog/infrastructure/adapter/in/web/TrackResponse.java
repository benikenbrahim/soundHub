package com.soundhub.catalog.infrastructure.adapter.in.web;

import com.soundhub.catalog.domain.model.Track;
import com.soundhub.catalog.domain.model.TrackClassification;
import com.soundhub.catalog.domain.model.TrackMetadata;
import com.soundhub.catalog.domain.model.TrackStatus;

import java.time.Instant;
import java.util.UUID;

public record TrackResponse(UUID id, String title, String artist, String genre, String description,
                            TrackClassification classification, TrackStatus status, Instant createdAt) {

    public static TrackResponse from(Track track) {
        TrackMetadata metadata = track.metadata();
        return new TrackResponse(track.id(), metadata.title(), metadata.artist(), metadata.genre(),
                metadata.description(), metadata.classification(), track.status(), track.createdAt());
    }
}
