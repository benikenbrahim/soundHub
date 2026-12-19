package com.soundhub.catalog.infrastructure.adapter.out.license;

import com.soundhub.catalog.application.port.out.LicenseAccess;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.UUID;

@Component
public class LicenseClient implements LicenseAccess {
    private final RestClient client;

    public LicenseClient(@Value("${LICENSE_SERVICE_URL:http://localhost:8084}") String url,
                         @Value("${SOUNDHUB_INTERNAL_TOKEN}") String token) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(3000);
        client = RestClient.builder().baseUrl(url).requestFactory(factory)
                .defaultHeader("X-SoundHub-Token", token).build();
    }

    @Override
    public boolean active(UUID trackId, String uid) {
        try {
            return Boolean.TRUE.equals(client.get().uri("/internal/licenses/{id}/active", trackId)
                    .header("X-SoundHub-Uid", uid).retrieve().body(Boolean.class));
        } catch (RestClientException e) {
            throw new IllegalStateException("License verification unavailable", e);
        }
    }
}
