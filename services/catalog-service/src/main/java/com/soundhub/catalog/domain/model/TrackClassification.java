package com.soundhub.catalog.domain.model;

import com.soundhub.catalog.domain.exception.InvalidTrackMetadataException;

import java.util.Locale;

public enum TrackClassification {
    FREE,
    PREMIUM;

    public static TrackClassification parse(String value) {
        if (value == null) {
            return null;
        }
        try {
            return valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new InvalidTrackMetadataException("Classification must be FREE or PREMIUM.");
        }
    }
}
