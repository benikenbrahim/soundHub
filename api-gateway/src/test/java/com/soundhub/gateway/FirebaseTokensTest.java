package com.soundhub.gateway;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

class FirebaseTokensTest {
    private static final String PROJECT = "sound-hub-4436a";
    private static RSAKey key;
    private static FirebaseTokens tokens;

    @BeforeAll
    static void setup() throws Exception {
        key = new RSAKeyGenerator(2048).keyID("test").generate();
        tokens = new FirebaseTokens(PROJECT, false, new ImmutableJWKSet<>(new JWKSet(key.toPublicJWK())));
    }

    private JWTClaimsSet.Builder claims() {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder().subject("uid").audience(PROJECT)
                .issuer("https://securetoken.google.com/" + PROJECT)
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300)))
                .claim("auth_time", now.getEpochSecond());
    }

    private String sign(JWTClaimsSet.Builder builder, RSAKey signingKey) throws Exception {
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test").build(), builder.build());
        jwt.sign(new RSASSASigner(signingKey));
        return jwt.serialize();
    }

    @Test
    void acceptsSignedIdentityAndDefaultsToListener() throws Exception {
        assertEquals(new FirebaseTokens.User("uid", "LISTENER"), tokens.verify(sign(claims(), key)));
        for (String role : new String[]{"ARTIST", "ADMIN", "LISTENER"}) {
            assertEquals(role, tokens.verify(sign(claims().claim("role", role), key)).role());
        }
    }

    @Test
    void rejectsUidsThatCannotIdentifyASingleFirestoreProfile() throws Exception {
        for (String uid : new String[]{"profiles/other", ".", "..", "__reserved__"}) {
            String token = sign(claims().subject(uid), key);
            assertThrows(IllegalArgumentException.class, () -> tokens.verify(token), uid);
        }
    }

    @Test
    void rejectsInvalidClaims() throws Exception {
        for (var builder : new JWTClaimsSet.Builder[]{claims().issuer("other"), claims().audience("other"),
                claims().subject(""), claims().expirationTime(new Date(0)), claims().issueTime(null),
                claims().claim("auth_time", Long.MAX_VALUE), claims().claim("role", "ORDER_SERVICE")}) {
            String token = sign(builder, key);
            assertThrows(Exception.class, () -> tokens.verify(token));
        }
    }

    @Test
    void verifiesSignaturesAndSeparatesRealAndDemoProjects() throws Exception {
        String unsigned = new PlainJWT(claims().build()).serialize();
        String invalid = sign(claims(), new RSAKeyGenerator(2048).generate());
        assertThrows(Exception.class, () -> tokens.verify(unsigned));
        assertThrows(Exception.class, () -> tokens.verify(invalid));
        assertThrows(IllegalArgumentException.class, () -> new FirebaseTokens(PROJECT, "localhost:9099"));
        assertThrows(IllegalArgumentException.class, () -> new FirebaseTokens("demo-soundhub", ""));
    }
}
