package com.soundhub.license.infrastructure.adapter.in;

import com.soundhub.license.application.port.in.CheckLicense;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

@RestController
public class LicenseAccessController {
    private final CheckLicense licenses;
    private final byte[] token;

    public LicenseAccessController(CheckLicense licenses, @Value("${SOUNDHUB_INTERNAL_TOKEN}") String token) {
        if (token.isBlank() || token.length() < 32) {
            throw new IllegalArgumentException("Set a strong SOUNDHUB_INTERNAL_TOKEN");
        }
        this.licenses = licenses;
        this.token = token.getBytes(StandardCharsets.UTF_8);
    }

    @GetMapping("/internal/licenses/{trackId}/active")
    public boolean active(@PathVariable UUID trackId, @RequestHeader("X-SoundHub-Uid") String uid,
                          @RequestHeader(value = "X-SoundHub-Token", defaultValue = "") String key) {
        if (!MessageDigest.isEqual(token, key.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return licenses.hasActiveLicense(trackId, uid);
    }
}
