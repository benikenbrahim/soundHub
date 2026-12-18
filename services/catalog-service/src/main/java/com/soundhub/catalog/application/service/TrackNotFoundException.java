package com.soundhub.catalog.application.service;

import java.util.UUID;

public class TrackNotFoundException extends RuntimeException {

    public TrackNotFoundException(UUID id) {
        super("Track " + id + " was not found.");
    }
}
