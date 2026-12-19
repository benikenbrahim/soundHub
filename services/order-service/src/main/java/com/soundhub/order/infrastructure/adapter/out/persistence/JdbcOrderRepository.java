package com.soundhub.order.infrastructure.adapter.out.persistence;

import com.soundhub.messaging.LicenseMessage;
import com.soundhub.messaging.Outbox;
import com.soundhub.messaging.PaymentMessage;
import com.soundhub.order.application.port.out.OrderRepository;
import com.soundhub.order.application.port.out.PurchaseStore;
import com.soundhub.order.domain.model.Order;
import com.soundhub.order.domain.model.PurchaseSaga;
import com.soundhub.order.domain.model.SagaEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcOrderRepository implements OrderRepository, PurchaseStore {

    private final JdbcTemplate jdbc;
    private final Outbox outbox;
    @org.springframework.beans.factory.annotation.Value("${reservation.timeout:15m}")
    private java.time.Duration timeout;

    public JdbcOrderRepository(JdbcTemplate jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public void save(Order order, String ownerUid) {
        PaymentMessage request = PaymentMessage.request(order.id(), order.trackId());
        jdbc.update("""
                INSERT INTO orders (id, track_id, status, created_at, payment_request_id, expires_at, owner_uid)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, order.id(), order.trackId(), order.status().name(), Timestamp.from(order.createdAt()),
                request.messageId(), Timestamp.from(order.createdAt().plus(timeout)), ownerUid);
        insertEvent(1, SagaEvent.reserved(order, ownerUid), request.messageId());
        outbox.enqueue(request);
    }

    @Override
    public boolean expired(UUID id) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM orders WHERE id = ? AND expires_at <= CURRENT_TIMESTAMP
                AND status IN ('ACCEPTED', 'PAID')
                """, Integer.class, id) == 1;
    }

    @Override
    public Optional<Order> findById(UUID id) {
        return jdbc.query("SELECT * FROM orders WHERE id = ?", (rs, row) -> new Order(
                rs.getObject("id", UUID.class), rs.getObject("track_id", UUID.class),
                Order.Status.valueOf(rs.getString("status")), rs.getTimestamp("created_at").toInstant(),
                rs.getObject("license_id", UUID.class)), id).stream().findFirst();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public PurchaseSaga loadForUpdate(UUID orderId) {
        // Serialize payment and license deliveries for this order until the listener commits.
        jdbc.queryForObject("SELECT id FROM orders WHERE id = ? FOR UPDATE", UUID.class, orderId);
        PurchaseSaga saga = new PurchaseSaga();
        jdbc.query("SELECT * FROM order_saga_events WHERE order_id = ? ORDER BY sequence_no", rs -> {
            SagaEvent event = new SagaEvent(SagaEvent.Type.valueOf(rs.getString("event_type")),
                    rs.getObject("event_id", UUID.class), orderId, rs.getObject("track_id", UUID.class),
                    rs.getObject("request_id", UUID.class), rs.getObject("payment_id", UUID.class),
                    rs.getObject("license_id", UUID.class), rs.getString("failure_reason"), rs.getString("owner_uid"));
            saga.apply(event, rs.getObject("next_request_id", UUID.class));
            if (saga.version() != rs.getInt("sequence_no")) {
                throw new IllegalStateException("Incomplete order history");
            }
        }, orderId);
        return saga;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(PurchaseSaga saga, SagaEvent event, LicenseMessage nextCommand) {
        insertEvent(saga.version(), event, nextCommand == null ? null : nextCommand.messageId());
        // Keep the RabbitMQ inbox message until Firestore accepts it. Late licenses
        // issued during cancellation will be revoked and must not announce a purchase.
        boolean notify = switch (event.type()) {
            case PAYMENT_FAILED, PAYMENT_REFUNDED -> true;
            case LICENSE_ISSUED -> saga.status() == Order.Status.COMPLETED;
            default -> false;
        };
        if (notify && saga.ownerUid() != null) {
            jdbc.update("INSERT INTO notification_outbox (message_id, owner_uid) VALUES (?, ?)",
                    event.eventId(), saga.ownerUid());
        }
        switch (event.type()) {
            case LICENSE_REVOKED, PAYMENT_REFUNDED, RESERVATION_RELEASED -> {
                String action = switch (event.type()) {
                    case LICENSE_REVOKED -> "REVOKE_LICENSE";
                    case PAYMENT_REFUNDED -> "REFUND_PAYMENT";
                    default -> "RELEASE_ORDER_RESERVATION";
                };
                int confirmed = jdbc.update("""
                        UPDATE prepared_compensations SET confirmed_at = CURRENT_TIMESTAMP
                        WHERE order_id = ? AND command_id = ? AND command_type = ?
                        AND dispatched_at IS NOT NULL AND confirmed_at IS NULL
                        """, event.orderId(), event.requestId(), action);
                if (confirmed != 1) {
                    throw new IllegalArgumentException("Unknown compensation command");
                }
                jdbc.update("UPDATE orders SET status = ? WHERE id = ?", saga.status().name(), event.orderId());
                return;
            }
            default -> { }
        }
        if (event.type() == SagaEvent.Type.PAYMENT_SUCCEEDED || event.type() == SagaEvent.Type.PAYMENT_FAILED) {
            jdbc.update("UPDATE orders SET status = ?, payment_id = ?, payment_event_id = ? WHERE id = ?",
                    saga.status().name(), event.paymentId(), event.eventId(), event.orderId());
        } else {
            jdbc.update("UPDATE orders SET status = ?, license_id = COALESCE(?, license_id) WHERE id = ?",
                    saga.status().name(), event.licenseId(), event.orderId());
        }
        if (nextCommand != null) {
            outbox.enqueue(nextCommand);
        }
        int sequence = 1;
        for (PurchaseSaga.Compensation command : saga.compensations()) {
            jdbc.update("""
                    INSERT INTO prepared_compensations
                    (command_id, order_id, sequence_no, command_type, cause_event_id, payment_id)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), event.orderId(), sequence++, command.name(), event.eventId(), event.paymentId());
        }
    }

    private void insertEvent(int sequence, SagaEvent event, UUID nextRequestId) {
        jdbc.update("""
                INSERT INTO order_saga_events
                (order_id, sequence_no, event_id, event_type, track_id, request_id, payment_id,
                 license_id, failure_reason, next_request_id, owner_uid)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, event.orderId(), sequence, event.eventId(), event.type().name(), event.trackId(),
                event.requestId(), event.paymentId(), event.licenseId(), event.failureReason(), nextRequestId, event.ownerUid());
    }
}
