package com.soundhub.catalog.application.port.in;

import com.soundhub.catalog.domain.model.TrackClassification;

public record TrackSearch(String query, String artist, String genre, TrackClassification classification,
                          int page, int size) {

    public TrackSearch {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Use a non-negative page and a size between 1 and 100.");
        }
        query = clean(query);
        artist = clean(artist);
        genre = clean(genre);
    }

    private static String clean(String value) {
        return value == null ? "" : value.strip();
    }
}
