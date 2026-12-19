package com.soundhub.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private final JdbcTemplate jdbc;
    private final RabbitTemplate rabbit;
    private final PurchaseCodec codec;

    public OutboxRelay(JdbcTemplate jdbc, RabbitTemplate rabbit, PurchaseCodec codec) {
        this.jdbc = jdbc;
        this.rabbit = rabbit;
        this.codec = codec;
    }

    // Lock one pending row through broker confirmation. Another worker can skip this row.
    @Scheduled(fixedDelayString = "${outbox.poll-ms:500}")
    @Transactional
    public void publishNext() {
        var pending = jdbc.query("""
                SELECT message_id, correlation_id, payload FROM payment_outbox
                WHERE published_at IS NULL AND next_attempt_at <= CURRENT_TIMESTAMP
                ORDER BY created_at LIMIT 1 FOR UPDATE SKIP LOCKED
                """, (rs, row) -> new Pending(rs.getObject("message_id", UUID.class), rs.getObject("correlation_id", UUID.class), rs.getString("payload")));
        if (pending.isEmpty()) {
            return;
        }

        Pending row = pending.getFirst();
        try {
            sendAndConfirm(row);
        } catch (Exception exception) {
            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("Purchase message {} remains pending: {}", row.id(), exception.getMessage());
            jdbc.update("""
                    UPDATE payment_outbox SET attempts = attempts + 1, next_attempt_at = ?
                    WHERE message_id = ?
                    """, Timestamp.from(Instant.now().plusSeconds(5)), row.id());
            return;
        }
        jdbc.update("UPDATE payment_outbox SET published_at = CURRENT_TIMESTAMP WHERE message_id = ?", row.id());
    }

    private void sendAndConfirm(Pending row) throws Exception {
        String json = row.payload();
        PurchaseMessage message = codec.read(json.getBytes(StandardCharsets.UTF_8));
        if (!row.id().equals(message.messageId()) || !row.orderId().equals(message.correlationId())) {
            throw new IllegalStateException("Outbox identifiers do not match the stored message");
        }
        String exchange = message.isCommand()
                ? PurchaseMessaging.COMMANDS : PurchaseMessaging.EVENTS;
        CorrelationData confirmation = new CorrelationData();
        rabbit.send(exchange, codec.routingKey(message), codec.toAmqp(message, json), confirmation);
        var result = confirmation.getFuture().get(5, TimeUnit.SECONDS);
        if (!result.isAck() || confirmation.getReturned() != null) {
            throw new IllegalStateException("Broker rejected or could not route the message");
        }
    }

    private record Pending(UUID id, UUID orderId, String payload) {
    }
}
