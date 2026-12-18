package com.soundhub.order.application.service;

import java.util.UUID;

public class TrackNotFoundException extends RuntimeException {

    public TrackNotFoundException(UUID trackId) {
        super("Track " + trackId + " was not found.");
    }
}
