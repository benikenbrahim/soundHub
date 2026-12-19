package com.soundhub.messaging;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public class Outbox {

    private final JdbcTemplate jdbc;
    private final PurchaseCodec codec;

    @Transactional(propagation = Propagation.MANDATORY)
    public void replayResult(java.util.UUID orderId, java.util.UUID requestId) {
        var results = jdbc.queryForList("""
                SELECT payload FROM payment_outbox WHERE correlation_id = ? AND published_at IS NOT NULL
                """, String.class, orderId);
        for (String payload : results) {
            PurchaseMessage result = codec.read(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            if (requestId.equals(result.requestId())) {
                republish(result.messageId(), orderId);
            }
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean republish(java.util.UUID messageId, java.util.UUID orderId) {
        return jdbc.update("""
                UPDATE payment_outbox SET published_at = NULL, next_attempt_at = CURRENT_TIMESTAMP
                WHERE message_id = ? AND correlation_id = ?
                """, messageId, orderId) == 1;
    }


    public Outbox(JdbcTemplate jdbc, PurchaseCodec codec) {
        this.jdbc = jdbc;
        this.codec = codec;
    }

    // A business write and its outgoing message must commit together.
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(PurchaseMessage message) {
        jdbc.update("INSERT INTO payment_outbox (message_id, correlation_id, payload) VALUES (?, ?, ?)",
                message.messageId(), message.correlationId(), codec.encode(message));
    }
}
