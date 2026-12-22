package com.soundhub.order;

import com.jayway.jsonpath.JsonPath;
import com.soundhub.messaging.CompensationMessage;
import com.soundhub.messaging.Outbox;
import com.soundhub.order.application.port.in.PurchaseUseCase;
import com.soundhub.order.infrastructure.adapter.in.CompensationListener;
import com.soundhub.order.infrastructure.adapter.out.persistence.RecoveryWorker;
import com.soundhub.order.infrastructure.adapter.out.persistence.OrderProjectionRebuilder;
import com.soundhub.messaging.LicenseMessage;
import com.soundhub.messaging.PaymentMessage;
import com.soundhub.messaging.PurchaseCodec;
import com.soundhub.order.infrastructure.adapter.in.messaging.PurchaseResultListener;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "SOUNDHUB_INTERNAL_TOKEN=local-test-internal-token-00000000000",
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

    @org.springframework.boot.test.context.TestConfiguration
    static class TrustedGateway {
        @org.springframework.context.annotation.Bean
        org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer identity() {
            return builder -> builder.defaultRequest(get("/")
                    .header("X-SoundHub-Token", "local-test-internal-token-00000000000")
                    .header("X-SoundHub-Uid", "test-owner")
                    .header("X-SoundHub-Role", "ADMIN"));
        }
    }

    private static HttpServer catalog;
    private final UUID trackId = UUID.randomUUID();
    private final AtomicReference<String> lookup = new AtomicReference<>();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PurchaseResultListener listener;

    @MockitoSpyBean
    private PurchaseCodec codec;

    @Autowired private Outbox outbox;
    @Autowired private PurchaseUseCase purchases;
    @Autowired private CompensationListener releases;
    @Autowired private OrderProjectionRebuilder projections;

    @Test
    void checkoutRetryHasOnePaymentAndPrivateHistory() throws Exception {
        catalogReplies(200, track("PUBLISHED", "PREMIUM"));
        var key = UUID.randomUUID();
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/v1/orders").header("Idempotency-Key", key.toString())
                    .contentType(APPLICATION_JSON).content("{\"trackId\":\"" + trackId + "\",\"offer\":\"PERSONAL\"}"))
                    .andExpect(status().isCreated());
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_outbox", Integer.class)).isOne();
        mvc.perform(get("/api/v1/orders"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].order.trackId").value(trackId.toString()))
                .andExpect(jsonPath("$[0].events[0]").value("ORDER_RESERVED"))
                .andExpect(jsonPath("$[0].expiresAt").exists());
        mvc.perform(get("/api/v1/orders").header("X-SoundHub-Uid", "other"))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void unavailableOfferCannotBecomeAPersonalPurchase() throws Exception {
        catalogReplies(200, track("PUBLISHED", "PREMIUM"));
        mvc.perform(post("/api/v1/orders").contentType(APPLICATION_JSON)
                .content("{\"trackId\":\"" + trackId + "\",\"offer\":\"EXCLUSIVE\"}"))
                .andExpect(status().isBadRequest());
        assertNoOrders();
    }

    @Test
    void rebuildUsesHistoryAndLeavesLegacyOrdersAlone() throws Exception {
        var payment = createPaymentRequest().result(UUID.randomUUID(), null);
        var license = licenseRequest(payment).result(UUID.randomUUID(), null);
        deliver(license);
        UUID legacy = UUID.randomUUID();
        jdbc.update("INSERT INTO orders(id, track_id, status, created_at) VALUES (?, ?, 'ACCEPTED', CURRENT_TIMESTAMP)",
                legacy, trackId);
        jdbc.update("UPDATE orders SET status='ACCEPTED', license_id=NULL, payment_id=NULL WHERE id=?",
                payment.orderId());

        assertThat(projections.rebuild()).isOne();
        assertThat(projections.rebuild()).isOne();
        assertThat(purchases.findOrder(legacy).orElseThrow().status().name()).isEqualTo("ACCEPTED");
        var restored = purchases.findOrder(payment.orderId()).orElseThrow();
        assertThat(restored.status().name()).isEqualTo("COMPLETED");
        assertThat(restored.licenseId()).isEqualTo(license.licenseId());
        assertThat(jdbc.queryForObject("SELECT payment_id FROM orders WHERE id=?", UUID.class, payment.orderId()))
                .isEqualTo(payment.paymentId());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_outbox", Integer.class)).isEqualTo(2);
    }

    @Test
    void rebuildRejectsAnEventSequenceGap() throws Exception {
        var payment = createPaymentRequest().result(UUID.randomUUID(), null);
        deliver(payment);
        jdbc.update("UPDATE order_saga_events SET sequence_no=3 WHERE sequence_no=2");
        assertThatThrownBy(projections::rebuild).hasMessageContaining("Incomplete order history");
        assertThat(orderStatus()).isEqualTo("PAID");
    }

    private RecoveryWorker worker() {
        return new RecoveryWorker(jdbc, purchases, outbox);
    }

    private CompensationMessage dispatch(String type) {
        worker().dispatch();
        worker().dispatch();
        String body = jdbc.queryForObject("""
                SELECT payload FROM payment_outbox o JOIN prepared_compensations c ON o.message_id=c.command_id
                WHERE c.confirmed_at IS NULL
                """, String.class);
        var command = (CompensationMessage) codec.read(body.getBytes(StandardCharsets.UTF_8));
        assertThat(command.type()).isEqualTo(type);
        return command;
    }

    private void confirm(CompensationMessage command) {
        var result = command.confirmed(UUID.randomUUID());
        var delivery = codec.toAmqp(result, codec.encode(result));
        delivery.getMessageProperties().setReceivedRoutingKey(codec.routingKey(result));
        listener.confirmation(delivery);
        listener.confirmation(delivery);
    }

    @Test
    void completedOrderWaitsForRevocationRefundAndRelease() throws Exception {
        var request = licenseRequest(createPaymentRequest().result(UUID.randomUUID(), null));
        deliver(request.result(UUID.randomUUID(), null));
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/v1/orders/{id}/cancel", request.orderId()))
                    .andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("CANCELLING"));
        }
        confirm(dispatch("REVOKE_LICENSE"));
        confirm(dispatch("REFUND_PAYMENT"));
        assertThat(orderStatus()).isEqualTo("CANCELLING");
        confirm(dispatch("RELEASE_ORDER_RESERVATION"));
        assertThat(orderStatus()).isEqualTo("CANCELLED");
        mvc.perform(post("/api/v1/orders/{id}/cancel", request.orderId())).andExpect(status().isOk());
        assertThat(compensations()).hasSize(3);
    }

    @Test
    void expiryHandlesALatePaymentWithoutRequestingALicense() throws Exception {
        var request = createPaymentRequest();
        jdbc.update("UPDATE orders SET expires_at = CURRENT_TIMESTAMP");
        worker().expireReservations();
        assertThat(orderStatus()).isEqualTo("CANCELLING");
        assertThat(compensations()).isEmpty();
        deliver(request.result(UUID.randomUUID(), null));
        assertThat(compensations()).containsExactly("REFUND_PAYMENT", "RELEASE_ORDER_RESERVATION");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_outbox", Integer.class)).isOne();
    }

    @Test
    void lateLicenseIsRevokedOnCancellation() throws Exception {
        var request = licenseRequest(createPaymentRequest().result(UUID.randomUUID(), null));
        purchases.cancel(request.orderId(), false);
        deliver(request.result(UUID.randomUUID(), null));
        assertThat(orderStatus()).isEqualTo("CANCELLING");
        assertThat(compensations()).containsExactly("REVOKE_LICENSE", "REFUND_PAYMENT", "RELEASE_ORDER_RESERVATION");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification_outbox", Integer.class)).isZero();
    }

    @Test
    void failedPaymentReleasesOnceAndWaitsForConfirmation() throws Exception {
        deliver(createPaymentRequest().result(UUID.randomUUID(), "Declined"));
        var command = dispatch("RELEASE_ORDER_RESERVATION");
        var delivery = codec.toAmqp(command, codec.encode(command));
        delivery.getMessageProperties().setReceivedRoutingKey(codec.routingKey(command));
        releases.receive(delivery);
        releases.receive(delivery);
        assertThat(jdbc.queryForObject("SELECT COUNT(released_at) FROM orders", Integer.class)).isOne();
        assertThat(orderStatus()).isEqualTo("PAYMENT_FAILED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_outbox", Integer.class)).isEqualTo(3);
        confirm(command);
        assertThat(orderStatus()).isEqualTo("CANCELLED");
    }

    @Test
    void missingRefundConfirmationRetriesSameCommandAndBlocksRelease() throws Exception {
        var request = licenseRequest(createPaymentRequest().result(UUID.randomUUID(), null));
        deliver(request.result(null, "Failed"));
        var refund = dispatch("REFUND_PAYMENT");
        jdbc.update("UPDATE payment_outbox SET published_at = ? WHERE message_id = ?",
                java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(120)), refund.messageId());
        worker().retryMissingResults();
        assertThat(dispatch("REFUND_PAYMENT")).isEqualTo(refund);
        assertThat(jdbc.queryForObject("SELECT COUNT(published_at) FROM payment_outbox", Integer.class)).isZero();
        confirm(refund);
        confirm(dispatch("RELEASE_ORDER_RESERVATION"));
        assertThat(orderStatus()).isEqualTo("CANCELLED");
    }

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
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void failedOutboxWriteRollsBackOrderAndReservation() throws Exception {
        catalogReplies(200, track("PUBLISHED", "PREMIUM"));
        doThrow(new IllegalStateException("Cannot encode command")).when(codec).encode(any());
        assertThatThrownBy(this::orderTrack).hasRootCauseMessage("Cannot encode command");
        assertNoOrders();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM order_saga_events", Integer.class)).isZero();
    }

    @Test
    void missingPaymentResultRetriesTheOriginalCommandBeforeExpiry() throws Exception {
        PaymentMessage command = createPaymentRequest();
        jdbc.update("UPDATE payment_outbox SET published_at = ?",
                java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(120)));
        worker().retryMissingResults();
        assertThat(jdbc.queryForObject("SELECT message_id FROM payment_outbox WHERE published_at IS NULL",
                UUID.class)).isEqualTo(command.messageId());
        assertThat(orderStatus()).isEqualTo("ACCEPTED");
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
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Payment result does not match an accepted order");
        assertThat(jdbc.queryForObject("SELECT status FROM orders", String.class)).isEqualTo("ACCEPTED");
    }

    @Test
    void aConflictingResultCannotReverseAPaidOrder() throws Exception {
        PaymentMessage request = createPaymentRequest();
        UUID paymentId = UUID.randomUUID();
        deliver(request.result(paymentId, null));
        assertThatThrownBy(() -> deliver(request.result(paymentId, "Declined")))
                .isInstanceOf(IllegalArgumentException.class)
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
        PaymentMessage request = (PaymentMessage) codec.read(json);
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

    private void deliver(LicenseMessage result) {
        var message = codec.toAmqp(result, codec.encode(result));
        message.getMessageProperties().setReceivedRoutingKey(codec.routingKey(result));
        listener.receiveLicense(message);
    }

    private LicenseMessage licenseRequest(PaymentMessage payment) {
        deliver(payment);
        String json = jdbc.queryForObject("""
                SELECT payload FROM payment_outbox WHERE message_id =
                (SELECT next_request_id FROM order_saga_events WHERE event_type = 'PAYMENT_SUCCEEDED')
                """, String.class);
        LicenseMessage command = (LicenseMessage) codec.read(json.getBytes(StandardCharsets.UTF_8));
        assertThat(command.type()).isEqualTo(LicenseMessage.REQUESTED);
        assertThat(command.paymentId()).isEqualTo(payment.paymentId());
        assertThat(command.orderId()).isEqualTo(payment.orderId());
        assertThat(command.trackId()).isEqualTo(payment.trackId());
        return command;
    }

    @Test
    void completesOnlyAfterBothResultsAndIgnoresLateRedeliveries() throws Exception {
        PaymentMessage payment = createPaymentRequest().result(UUID.randomUUID(), null);
        LicenseMessage command = licenseRequest(payment);
        assertThat(orderStatus()).isEqualTo("PAID");
        LicenseMessage issued = command.result(UUID.randomUUID(), null);
        deliver(issued);
        deliver(payment);
        deliver(issued);
        assertThat(jdbc.queryForList("SELECT message_id FROM notification_outbox", UUID.class))
                .containsExactly(issued.messageId());

        mvc.perform(get("/api/v1/orders/{id}", payment.orderId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.licenseId").value(issued.licenseId().toString()));
        assertThat(jdbc.queryForList("SELECT event_type FROM order_saga_events ORDER BY sequence_no", String.class))
                .containsExactly("ORDER_RESERVED", "PAYMENT_SUCCEEDED", "LICENSE_ISSUED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_outbox", Integer.class)).isEqualTo(2);
        assertThat(compensations()).isEmpty();
    }

    @Test
    void failedFirestoreDeliveryIsRetriedWithTheSameBuyerAndIdentifiers() throws Exception {
        var failure = createPaymentRequest().result(UUID.randomUUID(), "Declined");
        deliver(failure);
        deliver(failure);
        var attempts = new java.util.ArrayList<UUID>();
        var relay = new com.soundhub.order.infrastructure.adapter.out.persistence.NotificationRelay(
                jdbc, codec, (message, uid) -> {
                    assertThat(uid).isEqualTo("test-owner");
                    assertThat(message.correlationId()).isEqualTo(failure.orderId());
                    attempts.add(message.messageId());
                    if (attempts.size() == 1) throw new java.io.IOException("offline");
                });
        relay.deliver();
        assertThat(jdbc.queryForObject("SELECT attempts FROM notification_outbox", Integer.class)).isOne();
        jdbc.update("UPDATE notification_outbox SET next_attempt_at=CURRENT_TIMESTAMP");
        relay.deliver();
        relay.deliver();
        assertThat(attempts).containsExactly(failure.messageId(), failure.messageId());
    }

    @Test
    void paymentFailurePreparesOnlyAReleaseAndNoLicenseRequest() throws Exception {
        PaymentMessage failure = createPaymentRequest().result(UUID.randomUUID(), "Declined");
        deliver(failure);
        deliver(failure);
        assertThat(orderStatus()).isEqualTo("PAYMENT_FAILED");
        assertThat(compensations()).containsExactly("RELEASE_ORDER_RESERVATION");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_outbox", Integer.class)).isOne();
    }

    @Test
    void licenseFailurePreparesRefundAndReleaseWithoutSendingThem() throws Exception {
        LicenseMessage request = licenseRequest(createPaymentRequest().result(UUID.randomUUID(), null));
        LicenseMessage failure = request.result(null, "Declined");
        deliver(failure);
        deliver(failure);
        assertThat(orderStatus()).isEqualTo("LICENSE_FAILED");
        assertThat(compensations()).containsExactly("REFUND_PAYMENT", "RELEASE_ORDER_RESERVATION");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_outbox", Integer.class)).isEqualTo(2);
        assertThatThrownBy(() -> deliver(request.result(UUID.randomUUID(), null)))
                .hasMessageContaining("License result does not match");
        assertThat(orderStatus()).isEqualTo("LICENSE_FAILED");
    }

    @Test
    void rejectsLicenseBeforePayment() throws Exception {
        PaymentMessage request = createPaymentRequest();
        LicenseMessage early = LicenseMessage.request(request.orderId(), request.trackId(), UUID.randomUUID());
        assertThatThrownBy(() -> deliver(early.result(UUID.randomUUID(), null)))
                .hasMessageContaining("License result does not match");
        assertThat(orderStatus()).isEqualTo("ACCEPTED");
    }

    @Test
    void rejectsLicenseForAnotherOwner() throws Exception {
        var command = licenseRequest(createPaymentRequest().result(UUID.randomUUID(), null));
        assertThat(command.ownerUid()).isEqualTo("test-owner");
        var forged = new LicenseMessage(1, LicenseMessage.ISSUED, UUID.randomUUID(), command.orderId(),
                command.occurredAt(), command.orderId(), command.trackId(), command.paymentId(), command.messageId(),
                UUID.randomUUID(), null, "other");
        assertThatThrownBy(() -> deliver(forged)).hasMessageContaining("order owner");
        assertThat(orderStatus()).isEqualTo("PAID");
    }

    @Test
    void rejectsLicenseForAnotherPayment() throws Exception {
        LicenseMessage request = licenseRequest(createPaymentRequest().result(UUID.randomUUID(), null));
        LicenseMessage wrong = new LicenseMessage(1, LicenseMessage.ISSUED, UUID.randomUUID(), request.orderId(),
                request.occurredAt(), request.orderId(), request.trackId(), UUID.randomUUID(), request.messageId(),
                UUID.randomUUID(), null, request.ownerUid());
        assertThatThrownBy(() -> deliver(wrong)).hasMessageContaining("License result does not match");
        assertThat(orderStatus()).isEqualTo("PAID");
    }

    private String orderStatus() {
        return jdbc.queryForObject("SELECT status FROM orders", String.class);
    }

    private List<String> compensations() {
        return jdbc.queryForList("SELECT command_type FROM prepared_compensations ORDER BY sequence_no", String.class);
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
