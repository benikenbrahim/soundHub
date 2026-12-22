package com.soundhub.gateway;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@Component
public class FirebaseFilter implements WebFilter {
    private final FirebaseTokens tokens;
    private final String internalToken;

    public FirebaseFilter(FirebaseTokens tokens, @Value("${SOUNDHUB_INTERNAL_TOKEN}") String internalToken) {
        if (internalToken.isBlank() || internalToken.length() < 32) {
            throw new IllegalArgumentException("Set a strong SOUNDHUB_INTERNAL_TOKEN");
        }
        this.tokens = tokens;
        this.internalToken = internalToken;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        var request = exchange.getRequest();
        String path = request.getURI().getRawPath();
        if (path.equals("/actuator/health")) {
            return chain.filter(exchange);
        }
        var values = request.getHeaders().get(HttpHeaders.AUTHORIZATION);
        if (values == null || values.size() != 1 || !values.getFirst().startsWith("Bearer ")) {
            return reject(exchange, HttpStatus.UNAUTHORIZED);
        }
        // Nimbus may fetch Google's public signing keys on a cache miss.
        return Mono.fromCallable(() -> tokens.verify(values.getFirst().substring(7)))
                .subscribeOn(Schedulers.boundedElastic())
                .onErrorResume(error -> Mono.empty())
                .switchIfEmpty(Mono.defer(() -> reject(exchange, HttpStatus.UNAUTHORIZED).then(Mono.empty())))
                .flatMap(user -> {
                    boolean artistSales = "ARTIST".equals(user.role()) && HttpMethod.GET.equals(request.getMethod())
                            && path.equals("/api/v1/orders")
                            && java.util.List.of("studio").equals(request.getQueryParams().get("scope"));
                    if (!artistSales && !allowed(path, request.getMethod(), user.role())) {
                        return reject(exchange, HttpStatus.FORBIDDEN);
                    }
                    var trusted = request.mutate().headers(headers -> {
                        headers.remove(HttpHeaders.AUTHORIZATION);
                        headers.set("X-SoundHub-Uid", user.uid());
                        headers.set("X-SoundHub-Role", user.role());
                        headers.remove("X-SoundHub-Token");
                        if (path.startsWith("/api/v1/orders") || path.startsWith("/api/v1/tracks")
                                || path.equals("/api/v1/analytics") || path.startsWith("/api/v1/analytics/")) {
                            headers.set("X-SoundHub-Token", internalToken);
                        }
                    }).build();
                    return chain.filter(exchange.mutate().request(trusted).build());
                });
    }

    private boolean allowed(String path, HttpMethod method, String role) {
        if (role.equals("ADMIN")) {
            return true;
        }
        if (path.equals("/api/v1/tracks") || path.startsWith("/api/v1/tracks/")) {
            return method == HttpMethod.GET || role.equals("ARTIST");
        }
        return role.equals("LISTENER") && (path.equals("/api/v1/orders") || path.startsWith("/api/v1/orders/"));
    }

    private Mono<Void> reject(ServerWebExchange exchange, HttpStatus status) {
        exchange.getResponse().setStatusCode(status);
        if (status == HttpStatus.UNAUTHORIZED) {
            exchange.getResponse().getHeaders().set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        return exchange.getResponse().setComplete();
    }
}
