package com.soundhub.catalog.infrastructure.adapter.in.web;

import com.soundhub.catalog.domain.model.Track;
import com.soundhub.catalog.domain.model.TrackStatus;

import java.time.Instant;
import java.util.UUID;

public record TrackResponse(UUID id, String title, TrackStatus status, Instant createdAt) {

    public static TrackResponse from(Track track) {
        return new TrackResponse(track.id(), track.title(), track.status(), track.createdAt());
    }
}
