package com.soundhub.order.infrastructure.adapter.in.web;

import com.soundhub.order.application.port.out.CatalogAccessException;
import com.soundhub.order.application.service.TrackNotFoundException;
import com.soundhub.order.domain.exception.TrackNotPurchasableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = OrderController.class)
public class OrderExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail invalidFields(MethodArgumentNotValidException error) {
        if (error.getBindingResult().hasFieldErrors("offer")) {
            return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "This offer is unavailable.");
        }
        return invalidRequest();
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail invalidRequest() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Provide a valid trackId UUID.");
    }

    @ExceptionHandler(TrackNotFoundException.class)
    public ProblemDetail missingTrack(TrackNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(TrackNotPurchasableException.class)
    public ProblemDetail invalidTrack(TrackNotPurchasableException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(CatalogAccessException.class)
    public ProblemDetail catalogFailure(CatalogAccessException exception) {
        return switch (exception.reason()) {
            case UNAVAILABLE -> ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                    "Catalog is unavailable. Try again later.");
            case TIMEOUT -> ProblemDetail.forStatusAndDetail(HttpStatus.GATEWAY_TIMEOUT,
                    "Catalog did not respond in time.");
            case INVALID_RESPONSE -> ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                    "Catalog returned an invalid track response.");
        };
    }
}
