package com.soundhub.analytics;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class AdminAccessFilter extends OncePerRequestFilter {
    private final byte[] token;

    public AdminAccessFilter(@Value("${SOUNDHUB_INTERNAL_TOKEN}") String secret) {
        if (secret.isBlank() || secret.length() < 32) {
            throw new IllegalArgumentException("Set a strong SOUNDHUB_INTERNAL_TOKEN");
        }
        token = secret.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "/actuator/health".equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String key = request.getHeader("X-SoundHub-Token");
        String uid = request.getHeader("X-SoundHub-Uid");
        if (key == null || !MessageDigest.isEqual(token, key.getBytes(StandardCharsets.UTF_8))
                || uid == null || uid.isBlank()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        } else if (!"ADMIN".equals(request.getHeader("X-SoundHub-Role"))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        } else {
            chain.doFilter(request, response);
        }
    }
}
