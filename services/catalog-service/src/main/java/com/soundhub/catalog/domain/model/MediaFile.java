package com.soundhub.catalog.domain.model;

public record MediaFile(String key, String contentType, long size) {
    public enum Kind { audio, cover }
}
