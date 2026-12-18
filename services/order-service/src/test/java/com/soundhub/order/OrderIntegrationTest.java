package com.soundhub.order;

import com.jayway.jsonpath.JsonPath;
import com.soundhub.messaging.PaymentCodec;
import com.soundhub.messaging.PaymentMessage;
import com.soundhub.order.infrastructure.adapter.in.messaging.PaymentResultListener;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:order_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "spring.rabbitmq.dynamic=false",
        "outbox.enabled=false",
        "catalog.connect-timeout=500ms",
        "catalog.read-timeout=500ms"
})
@AutoConfigureMockMvc
@Transactional
class OrderIntegrationTest {

    private static HttpServer catalog;
    private final UUID trackId = UUID.randomUUID();
    private final AtomicReference<String> lookup = new AtomicReference<>();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PaymentResultListener listener;

    @Autowired
    private PaymentCodec codec;

    @DynamicPropertySource
    static void startCatalog(DynamicPropertyRegistry registry) throws IOException {
        catalog = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        catalog.start();
        registry.add("catalog.base-url", () -> "http://127.0.0.1:" + catalog.getAddress().getPort());
    }

    @AfterEach
    void removeResponse() {
        catalog.removeContext("/");
    }

    @AfterAll
    static void stopCatalog() {
        catalog.stop(0);
    }

    @Test
    void looksUpTrackAndStoresTheAcceptedOrder() throws Exception {
        catalogReplies(200, track("PUBLISHED", "PREMIUM"));

        String body = orderTrack()
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.trackId").value(trackId.toString()))
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        assertThat(lookup.get()).isEqualTo("GET /api/v1/tracks/" + trackId);
        UUID orderId = UUID.fromString(JsonPath.read(body, "$.id"));
        assertThat(jdbc.queryForObject(
                "SELECT track_id FROM orders WHERE id = ? AND status = 'ACCEPTED'", UUID.class, orderId))
                .isEqualTo(trackId);
    }

    @ParameterizedTest
    @CsvSource({"true,PAID", "false,PAYMENT_FAILED"})
    void appliesPaymentResultOnce(boolean approved, String expected) throws Exception {
        PaymentMessage request = createPaymentRequest();
        PaymentMessage result = request.result(UUID.randomUUID(), approved ? null : "Declined");
        deliver(result);
        deliver(result);
        mvc.perform(get("/api/v1/orders/{id}", request.orderId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(expected));
    }

    @Test
    void rejectsResultForADifferentRequestOnTheSameOrder() throws Exception {
        PaymentMessage request = createPaymentRequest();
        PaymentMessage other = PaymentMessage.request(request.orderId(), request.trackId());
        assertThatThrownBy(() -> deliver(other.result(UUID.randomUUID(), null)))
                .hasRootCauseInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Payment result does not match an accepted order");
        assertThat(jdbc.queryForObject("SELECT status FROM orders", String.class)).isEqualTo("ACCEPTED");
    }

    @Test
    void aConflictingResultCannotReverseAPaidOrder() throws Exception {
        PaymentMessage request = createPaymentRequest();
        UUID paymentId = UUID.randomUUID();
        deliver(request.result(paymentId, null));
        assertThatThrownBy(() -> deliver(request.result(paymentId, "Declined")))
                .hasRootCauseInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Payment result does not match an accepted order");
        assertThat(jdbc.queryForObject("SELECT status FROM orders", String.class)).isEqualTo("PAID");
    }

    private PaymentMessage createPaymentRequest() throws Exception {
        catalogReplies(200, track("PUBLISHED", "PREMIUM"));
        String body = orderTrack().andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID orderId = UUID.fromString(JsonPath.read(body, "$.id"));
        byte[] json = jdbc.queryForObject("""
                SELECT payload FROM payment_outbox WHERE correlation_id = ? AND published_at IS NULL
                """, String.class, orderId).getBytes(StandardCharsets.UTF_8);
        PaymentMessage request = codec.read(json);
        assertThat(request.type()).isEqualTo(PaymentMessage.REQUESTED);
        assertThat(request.trackId()).isEqualTo(trackId);
        assertThat(request.orderId()).isEqualTo(orderId);
        return request;
    }

    private void deliver(PaymentMessage result) {
        var message = codec.toAmqp(result, codec.encode(result));
        message.getMessageProperties().setReceivedRoutingKey(codec.routingKey(result));
        listener.receive(message);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"trackId\":null}", "{\"trackId\":\"invalid\"}"})
    void rejectsBadRequestsBeforeCallingCatalog(String request) throws Exception {
        catalogReplies(200, track("PUBLISHED", "PREMIUM"));
        mvc.perform(post("/api/v1/orders").contentType(APPLICATION_JSON).content(request))
                .andExpect(status().isBadRequest());
        assertThat(lookup.get()).isNull();
        assertNoOrders();
    }

    @ParameterizedTest
    @CsvSource({"DRAFT,PREMIUM", "ARCHIVED,PREMIUM", "PUBLISHED,FREE"})
    void rejectsIneligibleTracks(String status, String classification) throws Exception {
        catalogReplies(200, track(status, classification));
        orderTrack().andExpect(status().isConflict());
        assertNoOrders();
    }

    @ParameterizedTest
    @CsvSource({"404,404", "500,503", "503,503", "504,504"})
    void distinguishesMissingTracksFromServiceErrors(int upstream, int expected) throws Exception {
        catalogReplies(upstream, "{}");
        orderTrack().andExpect(status().is(expected));
        assertThat(lookup.get()).isEqualTo("GET /api/v1/tracks/" + trackId);
        assertNoOrders();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "broken", "{}", "wrong-id", "unknown-status", "unknown-classification"})
    void failsClosedOnInvalidCatalogData(String input) throws Exception {
        String body = switch (input) {
            case "wrong-id" -> track("PUBLISHED", "PREMIUM").replace(trackId.toString(), UUID.randomUUID().toString());
            case "unknown-status" -> track("OTHER", "PREMIUM");
            case "unknown-classification" -> track("PUBLISHED", "OTHER");
            default -> input;
        };
        catalogReplies(200, body);
        orderTrack().andExpect(status().isBadGateway());
        assertNoOrders();
    }

    @Test
    void timesOutWhenCatalogDoesNotRespond() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        catalog.createContext("/", exchange -> {
            try (exchange) {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });

        try {
            orderTrack().andExpect(status().isGatewayTimeout());
            assertNoOrders();
        } finally {
            release.countDown();
        }
    }

    private void catalogReplies(int code, String body) {
        catalog.createContext("/", exchange -> {
            try (exchange) {
                lookup.set(exchange.getRequestMethod() + " " + exchange.getRequestURI());
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(code, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
    }

    private String track(String status, String classification) {
        return """
                {"id":"%s","title":"Night Session","status":"%s","classification":"%s"}
                """.formatted(trackId, status, classification);
    }

    private ResultActions orderTrack() throws Exception {
        return mvc.perform(post("/api/v1/orders").contentType(APPLICATION_JSON)
                .content("{\"trackId\":\"" + trackId + "\"}"));
    }

    private void assertNoOrders() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM orders", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_outbox", Integer.class)).isZero();
    }
}
