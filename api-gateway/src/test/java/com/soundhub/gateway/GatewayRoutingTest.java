package com.soundhub.gateway;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.mockito.Mockito.when;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "SOUNDHUB_INTERNAL_TOKEN=local-test-internal-token-00000000000")
class GatewayRoutingTest {

    @MockitoBean FirebaseTokens tokens;

    @org.junit.jupiter.api.BeforeEach
    void roles() throws Exception {
        when(tokens.verify("admin")).thenReturn(new FirebaseTokens.User("admin", "ADMIN"));
        when(tokens.verify("artist")).thenReturn(new FirebaseTokens.User("artist", "ARTIST"));
        when(tokens.verify("listener")).thenReturn(new FirebaseTokens.User("buyer", "LISTENER"));
        when(tokens.verify("invalid")).thenThrow(new IllegalArgumentException());
    }

    @Test
    void rejectsMissingAndInvalidTokensAndForgedAdminHeader() {
        client.get().uri("/api/v1/orders").exchange().expectStatus().isUnauthorized();
        client.get().uri("/api/v1/orders").headers(h -> h.setBearerAuth("invalid"))
                .exchange().expectStatus().isUnauthorized();
        client.post().uri("/api/v1/tracks").headers(h -> h.setBearerAuth("listener"))
                .header("X-SoundHub-Role", "ADMIN").exchange().expectStatus().isForbidden();
    }

    @Test
    void analyticsRequiresVerifiedAdminEvenWithForgedHeaders() {
        String uri = "/api/v1/analytics/sales?period=month";
        client.get().uri(uri).exchange().expectStatus().isUnauthorized();
        for (String role : List.of("artist", "listener")) {
            client.get().uri(uri).headers(headers -> headers.setBearerAuth(role))
                    .header("X-SoundHub-Role", "ADMIN").exchange().expectStatus().isForbidden();
        }
    }

    private static final List<DisposableServer> services = new ArrayList<>();

    @Autowired
    private WebTestClient client;

    @DynamicPropertySource
    static void startServices(DynamicPropertyRegistry registry) {
        for (String name : List.of("CATALOG", "ORDER", "PAYMENT", "LICENSE", "ANALYTICS")) {
            // Each local server reports which service received the request and its original URI.
            DisposableServer server = HttpServer.create().host("127.0.0.1").port(0)
                    .handle((request, response) -> response.sendString(Mono.just(name + " " + request.uri())))
                    .bindNow();
            services.add(server);
            registry.add(name + "_SERVICE_URL", () -> "http://127.0.0.1:" + server.port());
        }
    }

    @AfterAll
    static void stopServices() {
        services.forEach(DisposableServer::disposeNow);
    }

    @ParameterizedTest
    @CsvSource({
            "CATALOG,   /api/v1/tracks",
            "ORDER,     /api/v1/orders/42",
            "PAYMENT,   /api/v1/payments/42",
            "LICENSE,   /api/v1/licenses/42",
            "ANALYTICS, /api/v1/analytics/sales?period=month"
    })
    void forwardsTheOriginalUriToTheMatchingService(String service, String uri) {
        client.get().uri(uri).headers(h -> h.setBearerAuth("admin")).exchange()
                .expectStatus().isOk()
                .expectBody(String.class).isEqualTo(service + " " + uri);
    }

    @Test
    void rejectsUnknownPaths() {
        client.get().uri("/api/v1/tracks-extra").headers(h -> h.setBearerAuth("admin")).exchange()
                .expectStatus().isNotFound();
    }

    @Test
    void reportsGatewayHealth() {
        client.get().uri("/actuator/health").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
    }
}
