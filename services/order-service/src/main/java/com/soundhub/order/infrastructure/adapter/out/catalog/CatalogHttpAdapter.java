package com.soundhub.order.infrastructure.adapter.out.catalog;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.soundhub.order.application.port.out.CatalogAccessException;
import com.soundhub.order.application.port.out.TrackCatalog;
import com.soundhub.order.domain.model.CatalogTrack;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.SocketTimeoutException;
import java.util.Optional;
import java.util.UUID;

import static com.soundhub.order.application.port.out.CatalogAccessException.Reason.INVALID_RESPONSE;
import static com.soundhub.order.application.port.out.CatalogAccessException.Reason.TIMEOUT;
import static com.soundhub.order.application.port.out.CatalogAccessException.Reason.UNAVAILABLE;

public class CatalogHttpAdapter implements TrackCatalog {

    private final RestClient client;

    public CatalogHttpAdapter(RestClient client) {
        this.client = client;
    }

    @Override
    public Optional<CatalogTrack> findById(UUID trackId) {
        try {
            ResponseEntity<TrackResponse> response = client.get()
                    .uri("/api/v1/tracks/{id}", trackId)
                    .retrieve()
                    .toEntity(TrackResponse.class);

            TrackResponse track = response.getBody();
            if (response.getStatusCode() != HttpStatus.OK || track == null || !trackId.equals(track.id())
                    || track.status() == null || track.classification() == null) {
                throw new CatalogAccessException(INVALID_RESPONSE, null);
            }
            return Optional.of(new CatalogTrack(track.id(), CatalogTrack.Status.valueOf(track.status()),
                    CatalogTrack.Classification.valueOf(track.classification())));
        } catch (HttpClientErrorException.NotFound exception) {
            return Optional.empty();
        } catch (RestClientException exception) {
            if (exception.contains(SocketTimeoutException.class)
                    || exception instanceof HttpServerErrorException.GatewayTimeout) {
                throw new CatalogAccessException(TIMEOUT, exception);
            }
            if (exception instanceof ResourceAccessException || exception instanceof HttpServerErrorException) {
                throw new CatalogAccessException(UNAVAILABLE, exception);
            }
            throw new CatalogAccessException(INVALID_RESPONSE, exception);
        } catch (IllegalArgumentException exception) {
            // An unknown status or classification must never authorize a purchase.
            throw new CatalogAccessException(INVALID_RESPONSE, exception);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TrackResponse(UUID id, String status, String classification) {
    }
}
