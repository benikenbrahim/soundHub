package com.soundhub.catalog.domain.model;

import com.soundhub.catalog.domain.exception.InvalidTrackTitleException;

import java.time.Instant;
import java.util.UUID;

public final class Track {

    private static final int MAX_TITLE_LENGTH = 200;

    private final UUID id;
    private final String title;
    private final TrackStatus status;
    private final Instant createdAt;

    private Track(UUID id, String title, TrackStatus status, Instant createdAt) {
        this.id = id;
        this.title = title;
        this.status = status;
        this.createdAt = createdAt;
    }

    public static Track createDraft(String title) {
        if (title == null || title.isBlank()) {
            throw new InvalidTrackTitleException("Track title must be a non-blank string.");
        }
        if (title.codePointCount(0, title.length()) > MAX_TITLE_LENGTH) {
            throw new InvalidTrackTitleException("Track title must be at most 200 characters.");
        }

        return new Track(UUID.randomUUID(), title, TrackStatus.DRAFT, Instant.now());
    }

    public UUID id() {
        return id;
    }

    public String title() {
        return title;
    }

    public TrackStatus status() {
        return status;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
