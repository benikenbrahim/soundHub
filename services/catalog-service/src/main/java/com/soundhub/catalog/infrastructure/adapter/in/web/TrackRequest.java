package com.soundhub.catalog.infrastructure.adapter.in.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.soundhub.catalog.domain.exception.InvalidTrackMetadataException;
import com.soundhub.catalog.domain.model.TrackClassification;
import com.soundhub.catalog.domain.model.TrackMetadata;

public record TrackRequest(JsonNode title, JsonNode artist, JsonNode genre, JsonNode description,
                           JsonNode classification) {

    // JsonNode keeps numbers and booleans from being silently converted to text.
    public TrackMetadata toMetadata() {
        return new TrackMetadata(title == null ? null : title.textValue(), text(artist, "Artist"),
                text(genre, "Genre"), text(description, "Description"),
                TrackClassification.parse(text(classification, "Classification")));
    }

    private static String text(JsonNode value, String name) {
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isTextual()) {
            throw new InvalidTrackMetadataException(name + " must be a string.");
        }
        return value.textValue();
    }
}
