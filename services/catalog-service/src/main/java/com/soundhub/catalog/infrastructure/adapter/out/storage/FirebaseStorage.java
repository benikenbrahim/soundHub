package com.soundhub.catalog.infrastructure.adapter.out.storage;

import com.google.auth.oauth2.GoogleCredentials;
import com.soundhub.catalog.application.port.out.MediaStorage;
import com.soundhub.catalog.domain.model.MediaFile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

// Firebase buckets support the Cloud Storage JSON API. Only this service holds storage credentials.
@Component
public class FirebaseStorage implements MediaStorage {
    private final String endpoint;
    private final String objects;
    private final boolean emulator;
    private GoogleCredentials credentials;

    public FirebaseStorage(@Value("${FIREBASE_STORAGE_BUCKET:sound-hub-4436a.firebasestorage.app}") String bucket,
                           @Value("${FIREBASE_STORAGE_EMULATOR_HOST:}") String host,
                           @Value("${FIREBASE_PROJECT_ID:sound-hub-4436a}") String project) {
        emulator = !host.isBlank();
        if (!bucket.matches("[a-z0-9][a-z0-9._-]+") || emulator != bucket.startsWith("demo-")
                || emulator != project.startsWith("demo-") || (emulator && !host.matches("[a-zA-Z0-9.-]+:[0-9]+"))) {
            throw new IllegalArgumentException("Use a demo- project and bucket only with the Storage emulator");
        }
        endpoint = emulator ? "http://" + host : "https://storage.googleapis.com";
        objects = "/storage/v1/b/" + bucket + "/o";
    }

    private synchronized String accessToken() throws IOException {
        if (emulator) return "owner";
        if (credentials == null) {
            credentials = GoogleCredentials.getApplicationDefault()
                    .createScoped("https://www.googleapis.com/auth/devstorage.read_write");
        }
        credentials.refreshIfExpired();
        return credentials.getAccessToken().getTokenValue();
    }

    private HttpURLConnection connect(String method, String path) throws IOException {
        var connection = (HttpURLConnection) URI.create(endpoint + path).toURL().openConnection();
        connection.setRequestMethod(method);
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(30000);
        connection.setRequestProperty("Authorization", "Bearer " + accessToken());
        return connection;
    }

    private InputStream response(HttpURLConnection connection) throws IOException {
        if (connection.getResponseCode() / 100 != 2) {
            connection.disconnect();
            throw new IOException("Storage request failed");
        }
        return connection.getInputStream();
    }

    private String encode(String key) {
        return URLEncoder.encode(key, StandardCharsets.UTF_8);
    }

    @Override
    public void upload(MediaFile file, InputStream data) throws IOException {
        var connection = connect("POST", "/upload" + objects + "?uploadType=media&name=" + encode(file.key()));
        connection.setDoOutput(true);
        connection.setFixedLengthStreamingMode(file.size());
        connection.setRequestProperty("Content-Type", file.contentType());
        try (var output = connection.getOutputStream()) {
            data.transferTo(output);
        }
        response(connection).close();
    }

    @Override
    public InputStream open(MediaFile file) throws IOException {
        return response(connect("GET", objects + "/" + encode(file.key()) + "?alt=media"));
    }

    @Override
    public void delete(String key) throws IOException {
        response(connect("DELETE", objects + "/" + encode(key))).close();
    }
}
