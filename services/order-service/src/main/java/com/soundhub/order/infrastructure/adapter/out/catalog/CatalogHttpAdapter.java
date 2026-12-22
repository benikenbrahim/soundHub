package com.soundhub.order.infrastructure.adapter.out.catalog;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.soundhub.order.application.port.out.ArtistTracks;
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
import static com.soundhub.order.application.port.out.CatalogAccessException.Reason.INVALID_RESPONSE;
import static com.soundhub.order.application.port.out.CatalogAccessException.Reason.TIMEOUT;
import static com.soundhub.order.application.port.out.CatalogAccessException.Reason.UNAVAILABLE;

import java.net.SocketTimeoutException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class CatalogHttpAdapter implements TrackCatalog, ArtistTracks {

    private final RestClient client;

    public CatalogHttpAdapter(RestClient client) {
        this.client = client;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Release(TrackResponse track) {}

    @Override
    public List<UUID> ownedBy(String uid) {
        try {
            var releases = client.get().uri("/api/v1/tracks?scope=studio")
                    .header("X-SoundHub-Role", "ARTIST").header("X-SoundHub-Uid", uid)
                    .retrieve().body(Release[].class);
            if (releases == null || Arrays.stream(releases).anyMatch(r -> r == null || r.track() == null || r.track().id() == null)) {
                throw new CatalogAccessException(INVALID_RESPONSE, null);
            }
            return Arrays.stream(releases).map(r -> r.track().id()).toList();
        } catch (RestClientException e) {
            throw new CatalogAccessException(UNAVAILABLE, e);
        }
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
