package com.soundhub.access;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.UUID;

// The gateway replaces client identity headers. Only trusted callers possess the internal token.
public class ServiceAccess implements WebMvcConfigurer, HandlerInterceptor {
    private final JdbcTemplate jdbc;
    private final byte[] token;
    private final String table;

    public ServiceAccess(JdbcTemplate jdbc, @Value("${SOUNDHUB_INTERNAL_TOKEN}") String token,
                         @Value("${spring.application.name}") String service) {
        if (token.isBlank() || token.length() < 32) {
            throw new IllegalArgumentException("Set a strong SOUNDHUB_INTERNAL_TOKEN");
        }
        this.jdbc = jdbc;
        this.token = token.getBytes(StandardCharsets.UTF_8);
        this.table = switch (service) {
            case "catalog-service" -> "tracks";
            case "order-service" -> "orders";
            default -> throw new IllegalArgumentException("Unknown service");
        };
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String key = request.getHeader("X-SoundHub-Token");
        if (key == null || !MessageDigest.isEqual(token, key.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        String role = request.getHeader("X-SoundHub-Role");
        boolean catalog = table.equals("tracks");
        boolean read = request.getMethod().equals("GET");
        var variables = (Map<?, ?>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        String id = variables == null ? null : (String) variables.get("id");
        if ("ORDER_SERVICE".equals(role) && catalog && read && "/api/v1/tracks/{id}".equals(
                request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE))) {
            return true;
        }

        String uid = request.getHeader("X-SoundHub-Uid");
        if (uid == null || uid.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        if ("ADMIN".equals(role)) {
            return true;
        }
        boolean artist = "ARTIST".equals(role);
        boolean listener = "LISTENER".equals(role);
        if (!catalog && artist && read && "/api/v1/orders".equals(request.getRequestURI())
                && java.util.Arrays.equals(request.getParameterValues("scope"), new String[]{"studio"})) {
            return true;
        }
        if (catalog ? !(artist || (listener && read)) : !listener) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (id != null) {
            UUID resource;
            try {
                resource = UUID.fromString(id);
            } catch (IllegalArgumentException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            var permitted = jdbc.query("SELECT owner_uid, status FROM " + table + " WHERE id = ?",
                    (rs, row) -> (catalog && read && "PUBLISHED".equals(rs.getString("status")))
                            || (catalog ? artist : listener) && uid.equals(rs.getString("owner_uid")), resource);
            if (permitted.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            if (!permitted.getFirst()) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            }
        }
        return true;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void assignOwner(UUID id, String uid) {
        if (jdbc.update("UPDATE " + table + " SET owner_uid = ? WHERE id = ? AND owner_uid IS NULL", uid, id) != 1) {
            throw new IllegalStateException("Could not assign resource owner");
        }
    }
}
