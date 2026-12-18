package com.soundhub.order.infrastructure.adapter.out.persistence;

import com.soundhub.messaging.Outbox;
import com.soundhub.messaging.PaymentMessage;
import com.soundhub.order.application.port.out.OrderPaymentStore;
import com.soundhub.order.application.port.out.OrderRepository;
import com.soundhub.order.domain.model.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcOrderRepository implements OrderRepository, OrderPaymentStore {

    private final JdbcTemplate jdbc;
    private final Outbox outbox;

    public JdbcOrderRepository(JdbcTemplate jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public void save(Order order) {
        PaymentMessage request = PaymentMessage.request(order.id(), order.trackId());
        jdbc.update("""
                INSERT INTO orders (id, track_id, status, created_at, payment_request_id)
                VALUES (?, ?, ?, ?, ?)
                """, order.id(), order.trackId(), order.status().name(), Timestamp.from(order.createdAt()),
                request.messageId());
        outbox.enqueue(request);
    }

    @Override
    public Optional<Order> findById(UUID id) {
        return jdbc.query("SELECT * FROM orders WHERE id = ?", (rs, row) -> new Order(
                rs.getObject("id", UUID.class), rs.getObject("track_id", UUID.class),
                Order.Status.valueOf(rs.getString("status")), rs.getTimestamp("created_at").toInstant()), id)
                .stream().findFirst();
    }

    @Override
    @Transactional
    public void recordResult(PaymentMessage result, Order.Status status) {
        int updated = jdbc.update("""
                UPDATE orders SET status = ?, payment_id = ?, payment_event_id = ?
                WHERE id = ? AND track_id = ? AND payment_request_id = ? AND status = 'ACCEPTED'
                """, status.name(), result.paymentId(), result.messageId(),
                result.orderId(), result.trackId(), result.requestId());
        if (updated == 0) {
            // A matching redelivery is harmless. Never overwrite a different outcome.
            int duplicates = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM orders WHERE id = ? AND track_id = ? AND payment_request_id = ?
                    AND payment_id = ? AND payment_event_id = ? AND status = ?
                    """, Integer.class, result.orderId(), result.trackId(), result.requestId(),
                    result.paymentId(), result.messageId(), status.name());
            if (duplicates == 0) {
                throw new IllegalArgumentException("Payment result does not match an accepted order");
            }
        }
    }
}
