package com.soundhub.catalog.infrastructure.adapter.in.web;

import com.soundhub.catalog.application.port.in.CreateTrackUseCase;
import com.soundhub.catalog.domain.exception.InvalidTrackTitleException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tracks")
public class TrackController {

    private final CreateTrackUseCase createTrackUseCase;

    public TrackController(CreateTrackUseCase createTrackUseCase) {
        this.createTrackUseCase = createTrackUseCase;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TrackResponse createTrack(@RequestBody CreateTrackRequest request) {
        return TrackResponse.from(createTrackUseCase.createTrack(request.title()));
    }

    @ExceptionHandler(InvalidTrackTitleException.class)
    public ProblemDetail invalidTrackTitle(InvalidTrackTitleException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }
}
