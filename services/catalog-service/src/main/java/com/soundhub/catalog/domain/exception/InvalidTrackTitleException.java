package com.soundhub.catalog.domain.exception;

public class InvalidTrackTitleException extends InvalidTrackMetadataException {

    public InvalidTrackTitleException(String message) {
        super(message);
    }
}
