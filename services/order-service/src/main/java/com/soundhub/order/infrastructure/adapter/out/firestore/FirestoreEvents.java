package com.soundhub.order.infrastructure.adapter.out.firestore;

import com.google.auth.oauth2.GoogleCredentials;
import com.soundhub.messaging.PurchaseMessage;
import com.soundhub.order.application.port.out.NotificationEvents;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "notifications.enabled", havingValue = "true")
public class FirestoreEvents implements NotificationEvents {
    private final RestClient client;
    private final boolean emulator;
    private GoogleCredentials credentials;

    public FirestoreEvents(@Value("${FIREBASE_PROJECT_ID:sound-hub-4436a}") String project,
                           @Value("${FIRESTORE_EMULATOR_HOST:}") String host) {
        emulator = !host.isBlank();
        if (emulator != project.startsWith("demo-") || !project.matches("[a-z0-9-]+")
                || (emulator && !host.matches("[a-zA-Z0-9.-]+:[0-9]+"))) {
            throw new IllegalArgumentException("Use a demo- project only with the Firestore emulator");
        }
        String origin = emulator ? "http://" + host : "https://firestore.googleapis.com";
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        client = RestClient.builder().requestFactory(factory)
                .baseUrl(origin + "/v1/projects/" + project + "/databases/(default)/documents").build();
    }

    private String token() throws IOException {
        if (emulator) return "owner";
        if (credentials == null) {
            credentials = GoogleCredentials.getApplicationDefault()
                    .createScoped("https://www.googleapis.com/auth/datastore");
        }
        credentials.refreshIfExpired();
        return credentials.getAccessToken().getTokenValue();
    }

    @Override
    public void publish(PurchaseMessage message, String ownerUid) throws IOException {
        // Only forward identifiers and event type, never payment details or failure reasons.
        var fields = Map.of(
                "version", Map.of("integerValue", "1"),
                "type", text(message.type()),
                "messageId", text(message.messageId()),
                "correlationId", text(message.correlationId()),
                "orderId", text(message.orderId()),
                "trackId", text(message.trackId()),
                "ownerUid", text(ownerUid));
        String bearer = token();
        try {
            client.post().uri("/purchaseEvents?documentId={id}", message.messageId())
                    .headers(h -> h.setBearerAuth(bearer)).body(Map.of("fields", fields))
                    .retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.Conflict duplicate) {
            // A previous attempt may have committed before the HTTP response was lost.
            var existing = client.get().uri("/purchaseEvents/{id}", message.messageId())
                    .headers(h -> h.setBearerAuth(bearer)).retrieve().body(Map.class);
            if (existing == null || !fields.equals(existing.get("fields"))) {
                throw new IOException("Conflicting Firestore event");
            }
        }
    }

    private static Map<String, String> text(Object value) {
        return Map.of("stringValue", value.toString());
    }
}
