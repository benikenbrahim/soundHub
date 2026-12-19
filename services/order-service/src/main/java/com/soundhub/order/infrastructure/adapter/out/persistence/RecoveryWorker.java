package com.soundhub.order.infrastructure.adapter.out.persistence;

import com.soundhub.messaging.CompensationMessage;
import com.soundhub.messaging.Outbox;
import com.soundhub.order.application.port.in.PurchaseUseCase;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "outbox.enabled", matchIfMissing = true)
public class RecoveryWorker {
    private final JdbcTemplate jdbc;
    private final PurchaseUseCase purchases;
    private final Outbox outbox;

    public RecoveryWorker(JdbcTemplate jdbc, PurchaseUseCase purchases, Outbox outbox) {
        this.jdbc = jdbc;
        this.purchases = purchases;
        this.outbox = outbox;
    }

    @Scheduled(fixedDelay = 1000)
    @Transactional
    public void expireReservations() {
        var expired = jdbc.queryForList("""
                SELECT id FROM orders WHERE status IN ('ACCEPTED', 'PAID')
                AND expires_at <= CURRENT_TIMESTAMP ORDER BY expires_at LIMIT 10 FOR UPDATE SKIP LOCKED
                """, UUID.class);
        for (UUID id : expired) {
            purchases.cancel(id, true);
        }
    }

    // The first unconfirmed step blocks later steps, even across a restart.
    @Scheduled(fixedDelay = 500)
    @Transactional
    public void dispatch() {
        var commands = jdbc.query("""
                SELECT c.*, o.track_id, o.license_id FROM prepared_compensations c
                JOIN orders o ON o.id = c.order_id
                WHERE c.confirmed_at IS NULL AND c.dispatched_at IS NULL
                AND NOT EXISTS (SELECT 1 FROM prepared_compensations prior
                    WHERE prior.order_id = c.order_id AND prior.sequence_no < c.sequence_no
                    AND prior.confirmed_at IS NULL)
                ORDER BY c.created_at LIMIT 1 FOR UPDATE SKIP LOCKED
                """, (rs, row) -> {
            String type = rs.getString("command_type");
            UUID order = rs.getObject("order_id", UUID.class);
            UUID license = type.equals("REVOKE_LICENSE") ? rs.getObject("license_id", UUID.class) : null;
            return new CompensationMessage(1, type, rs.getObject("command_id", UUID.class), order,
                    Instant.now(), order, rs.getObject("track_id", UUID.class),
                    rs.getObject("payment_id", UUID.class), license, null);
        });
        for (CompensationMessage command : commands) {
            outbox.enqueue(command);
            jdbc.update("UPDATE prepared_compensations SET dispatched_at = CURRENT_TIMESTAMP WHERE command_id = ?",
                    command.messageId());
        }
    }

    // Retry missing results with the original command ID, even after a broker confirm.
    @Scheduled(fixedDelay = 10000)
    @Transactional
    public void retryMissingResults() {
        jdbc.update("""
                UPDATE payment_outbox SET published_at = NULL, next_attempt_at = CURRENT_TIMESTAMP
                WHERE published_at < ? AND (
                    message_id IN (SELECT command_id FROM prepared_compensations WHERE confirmed_at IS NULL)
                    OR message_id IN (
                        SELECT e.next_request_id FROM order_saga_events e JOIN orders o ON e.order_id = o.id
                        WHERE o.status IN ('ACCEPTED', 'PAID', 'CANCELLING') AND e.next_request_id IS NOT NULL
                        AND NOT EXISTS (SELECT 1 FROM order_saga_events r WHERE r.request_id = e.next_request_id)
                    ))
                """, Timestamp.from(Instant.now().minusSeconds(60)));
    }
}
