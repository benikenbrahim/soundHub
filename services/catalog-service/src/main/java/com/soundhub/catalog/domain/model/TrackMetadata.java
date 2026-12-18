package com.soundhub.catalog.domain.model;

import com.soundhub.catalog.domain.exception.InvalidTrackMetadataException;
import com.soundhub.catalog.domain.exception.InvalidTrackTitleException;

public record TrackMetadata(String title, String artist, String genre, String description,
                            TrackClassification classification) {

    public TrackMetadata {
        if (title == null || title.isBlank()) {
            throw new InvalidTrackTitleException("Track title must be a non-blank string.");
        }
        if (title.codePointCount(0, title.length()) > 200) {
            throw new InvalidTrackTitleException("Track title must be at most 200 characters.");
        }
        artist = optionalText(artist, "Artist", 200);
        genre = optionalText(genre, "Genre", 100);
        description = optionalText(description, "Description", 2000);
        if (classification == null) {
            classification = TrackClassification.FREE;
        }
    }

    private static String optionalText(String value, String field, int maxLength) {
        if (value == null) {
            return null;
        }
        String text = value.strip();
        if (text.isEmpty() || text.codePointCount(0, text.length()) > maxLength) {
            throw new InvalidTrackMetadataException(
                    field + " must contain between 1 and " + maxLength + " characters.");
        }
        return text;
    }
}
