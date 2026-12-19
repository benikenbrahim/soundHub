package com.soundhub.order.infrastructure.adapter.out.persistence;

import com.soundhub.messaging.PurchaseCodec;
import com.soundhub.order.application.port.out.NotificationEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "notifications.enabled", havingValue = "true")
public class NotificationRelay {
    private static final Logger log = LoggerFactory.getLogger(NotificationRelay.class);
    private final JdbcTemplate jdbc;
    private final PurchaseCodec codec;
    private final NotificationEvents events;

    public NotificationRelay(JdbcTemplate jdbc, PurchaseCodec codec, NotificationEvents events) {
        this.jdbc = jdbc;
        this.codec = codec;
        this.events = events;
    }

    private record Pending(UUID id, String owner, String payload, int attempts) {}

    @Scheduled(fixedDelay = 2000)
    public void deliver() {
        var pending = jdbc.query("""
                SELECT n.message_id, n.owner_uid, i.payload, n.attempts
                FROM notification_outbox n JOIN message_inbox i ON i.message_id = n.message_id
                WHERE n.delivered_at IS NULL AND n.next_attempt_at <= CURRENT_TIMESTAMP
                ORDER BY n.next_attempt_at LIMIT 20
                """, (rs, row) -> new Pending(rs.getObject(1, UUID.class), rs.getString(2),
                        rs.getString(3), rs.getInt(4)));
        for (var item : pending) {
            try {
                var message = codec.read(item.payload().getBytes(StandardCharsets.UTF_8));
                events.publish(message, item.owner());
                jdbc.update("UPDATE notification_outbox SET delivered_at = CURRENT_TIMESTAMP WHERE message_id = ?",
                        item.id());
                log.info("Notification delivered messageId={} correlationId={}", item.id(), message.correlationId());
            } catch (IOException | RuntimeException failure) {
                long seconds = Math.min(300, 2L << Math.min(item.attempts(), 8));
                jdbc.update("""
                        UPDATE notification_outbox SET attempts = attempts + 1, next_attempt_at = ?
                        WHERE message_id = ? AND delivered_at IS NULL
                        """, Timestamp.from(Instant.now().plusSeconds(seconds)), item.id());
                log.warn("Retrying notification messageId={} in {}s ({})", item.id(), seconds,
                        failure.getClass().getSimpleName());
            }
        }
    }
}
