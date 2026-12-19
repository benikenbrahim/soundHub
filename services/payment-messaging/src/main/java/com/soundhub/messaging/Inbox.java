package com.soundhub.messaging;

import org.springframework.amqp.core.Message;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

public class Inbox {
    private final JdbcTemplate jdbc;
    private final PurchaseCodec codec;
    private final Outbox outbox;

    public Inbox(JdbcTemplate jdbc, PurchaseCodec codec, Outbox outbox) {
        this.jdbc = jdbc;
        this.codec = codec;
        this.outbox = outbox;
    }

    // The unique insert serializes competing deliveries. A handler failure rolls back the claim.
    @Transactional
    public <T extends PurchaseMessage> void receive(Message delivery, Class<T> contract,
                                                      boolean command, Consumer<T> handler) {
        T message = codec.decode(delivery, contract, command);
        int inserted = jdbc.update("""
                INSERT INTO message_inbox (message_id, payload) VALUES (?, ?) ON CONFLICT DO NOTHING
                """, message.messageId(), codec.encode(message));
        if (inserted == 1) {
            handler.accept(message);
            return;
        }

        String original = jdbc.queryForObject("SELECT payload FROM message_inbox WHERE message_id = ?",
                String.class, message.messageId());
        if (!message.equals(codec.read(original.getBytes(StandardCharsets.UTF_8)))) {
            throw new IllegalArgumentException("Message ID reused with different data");
        }
        // The command may have been retried because the original result was lost.
        if (command) {
            outbox.replayResult(message.orderId(), message.messageId());
        }
    }
}
