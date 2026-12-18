package com.soundhub.order.domain.exception;

public class TrackNotPurchasableException extends RuntimeException {

    public TrackNotPurchasableException(String message) {
        super(message);
    }
}
