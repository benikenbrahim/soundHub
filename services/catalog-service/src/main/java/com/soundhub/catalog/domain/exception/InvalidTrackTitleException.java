package com.soundhub.catalog.domain.exception;

public class InvalidTrackTitleException extends IllegalArgumentException {

    public InvalidTrackTitleException(String message) {
        super(message);
    }
}
