package com.soundhub.catalog.infrastructure.adapter.in.web;

import com.soundhub.catalog.application.port.in.ManageTracksUseCase;
import com.soundhub.catalog.application.port.in.QueryTracksUseCase;
import com.soundhub.catalog.application.port.in.TrackSearch;
import com.soundhub.catalog.domain.model.TrackClassification;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tracks")
public class TrackController {

    private final ManageTracksUseCase commands;
    private final QueryTracksUseCase queries;

    public TrackController(ManageTracksUseCase commands, QueryTracksUseCase queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TrackResponse createTrack(@RequestBody TrackRequest request) {
        return TrackResponse.from(commands.createTrack(request.toMetadata()));
    }

    @GetMapping("/{id}")
    public TrackResponse getTrack(@PathVariable UUID id) {
        return TrackResponse.from(queries.getTrack(id));
    }

    @PutMapping("/{id}")
    public TrackResponse updateTrack(@PathVariable UUID id, @RequestBody TrackRequest request) {
        return TrackResponse.from(commands.updateTrack(id, request.toMetadata()));
    }

    @PostMapping("/{id}/publish")
    public TrackResponse publish(@PathVariable UUID id) {
        return TrackResponse.from(commands.publishTrack(id));
    }

    @PostMapping("/{id}/unpublish")
    public TrackResponse unpublish(@PathVariable UUID id) {
        return TrackResponse.from(commands.unpublishTrack(id));
    }

    @PostMapping("/{id}/archive")
    public TrackResponse archive(@PathVariable UUID id) {
        return TrackResponse.from(commands.archiveTrack(id));
    }

    @GetMapping
    public List<TrackResponse> searchPublished(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String artist,
            @RequestParam(required = false) String genre,
            @RequestParam(required = false) String classification,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        TrackSearch search = new TrackSearch(q, artist, genre, TrackClassification.parse(classification), page, size);
        return queries.searchPublished(search).stream().map(TrackResponse::from).toList();
    }
}
