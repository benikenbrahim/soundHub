package com.soundhub.gateway;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Set;

@Component
public class FirebaseTokens {
    private static final String KEYS =
            "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";
    private final DefaultJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
    private final String project;
    private final boolean emulator;

    public record User(String uid, String role) {}

    @Autowired
    public FirebaseTokens(@Value("${firebase.project-id}") String project,
                          @Value("${firebase.emulator-host}") String emulatorHost) throws Exception {
        this(project, !emulatorHost.isBlank(), JWKSourceBuilder.create(URI.create(KEYS).toURL()).build());
    }

    FirebaseTokens(String project, boolean emulator, JWKSource<SecurityContext> keys) {
        if (project.isBlank() || emulator != project.startsWith("demo-")) {
            throw new IllegalArgumentException("Use a demo- project only with FIREBASE_AUTH_EMULATOR_HOST");
        }
        this.project = project;
        this.emulator = emulator;
        processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.RS256, keys));
    }

    public User verify(String token) throws Exception {
        // Only the local Auth emulator issues unsigned tokens. Never fall back after a signature error.
        JWTClaimsSet claims = emulator ? PlainJWT.parse(token).getJWTClaimsSet() : processor.process(token, null);
        Instant now = Instant.now();
        String uid = claims.getSubject();
        Long authTime = claims.getLongClaim("auth_time");
        if (!("https://securetoken.google.com/" + project).equals(claims.getIssuer())
                || !List.of(project).equals(claims.getAudience())
                || uid == null || !uid.matches("[!-~]{1,128}")
                // The same verified UID becomes a profile document ID in Firestore.
                || uid.contains("/") || uid.equals(".") || uid.equals("..") || uid.matches("__.*__")
                || claims.getExpirationTime() == null || !claims.getExpirationTime().toInstant().isAfter(now)
                || claims.getIssueTime() == null || claims.getIssueTime().toInstant().isAfter(now)
                || authTime == null || authTime <= 0 || authTime > now.getEpochSecond()) {
            throw new IllegalArgumentException("Invalid Firebase ID token");
        }
        Object role = claims.getClaims().getOrDefault("role", "LISTENER");
        if (!(role instanceof String value) || !Set.of("LISTENER", "ARTIST", "ADMIN").contains(value)) {
            throw new IllegalArgumentException("Unknown Firebase role");
        }
        return new User(uid, value);
    }
}
