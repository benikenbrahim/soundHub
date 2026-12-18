package com.soundhub.catalog.infrastructure.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

public record CreateTrackRequest(String title) {

    @JsonCreator
    public static CreateTrackRequest fromJson(@JsonProperty("title") JsonNode title) {
        // Reading the JSON node prevents Jackson from coercing numbers or booleans to strings.
        return new CreateTrackRequest(title == null ? null : title.textValue());
    }
}
