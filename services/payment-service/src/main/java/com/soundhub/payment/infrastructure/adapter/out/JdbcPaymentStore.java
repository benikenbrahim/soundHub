package com.soundhub.payment.infrastructure.adapter.out;

import com.soundhub.messaging.Outbox;
import com.soundhub.messaging.PaymentMessage;
import com.soundhub.payment.application.port.out.PaymentStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class JdbcPaymentStore implements PaymentStore {

    private final JdbcTemplate jdbc;
    private final Outbox outbox;

    public JdbcPaymentStore(JdbcTemplate jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    public boolean claim(UUID paymentId, PaymentMessage request) {
        // Unique constraints protect both redelivery and concurrent requests for one order.
        int inserted = jdbc.update("""
                INSERT INTO payments (id, request_id, order_id, track_id, status)
                VALUES (?, ?, ?, ?, 'PROCESSING') ON CONFLICT DO NOTHING
                """, paymentId, request.messageId(), request.orderId(), request.trackId());
        if (inserted == 0 && !matchesExistingPayment(request)) {
            throw new IllegalArgumentException("Conflicting payment request identifiers");
        }
        if (inserted == 0) {
            outbox.replayResult(request.orderId(), request.messageId());
        }
        return inserted == 1;
    }

    private boolean matchesExistingPayment(PaymentMessage request) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM payments WHERE order_id = ? AND track_id = ?
                """, Integer.class, request.orderId(), request.trackId()) == 1;
    }

    @Override
    public void complete(PaymentMessage result) {
        String status = PaymentMessage.SUCCEEDED.equals(result.type()) ? "SUCCEEDED" : "FAILED";
        int updated = jdbc.update("""
                UPDATE payments SET status = ?, failure_reason = ?
                WHERE id = ? AND status = 'PROCESSING'
                """, status, result.failureReason(), result.paymentId());
        if (updated != 1) {
            throw new IllegalStateException("Payment is not processing");
        }
        outbox.enqueue(result);
    }
}
