package com.soundhub.catalog.domain.exception;

public class InvalidTrackMetadataException extends IllegalArgumentException {

    public InvalidTrackMetadataException(String message) {
        super(message);
    }
}
