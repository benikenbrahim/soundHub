package com.soundhub.messaging;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public class Outbox {

    private final JdbcTemplate jdbc;
    private final PaymentCodec codec;

    public Outbox(JdbcTemplate jdbc, PaymentCodec codec) {
        this.jdbc = jdbc;
        this.codec = codec;
    }

    // A business write and its outgoing message must commit together.
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(PaymentMessage message) {
        jdbc.update("INSERT INTO payment_outbox (message_id, correlation_id, payload) VALUES (?, ?, ?)",
                message.messageId(), message.correlationId(), codec.encode(message));
    }
}
