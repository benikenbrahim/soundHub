package com.soundhub.order.infrastructure.adapter.out.persistence;

import com.soundhub.order.application.port.out.PurchaseStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Component
public class OrderProjectionRebuilder {
    private final JdbcTemplate jdbc;
    private final PurchaseStore purchases;

    public OrderProjectionRebuilder(JdbcTemplate jdbc, PurchaseStore purchases) {
        this.jdbc = jdbc;
        this.purchases = purchases;
    }

    // Replay only orders with history. Operational timestamps are not part of the event stream.
    @Transactional
    public int rebuild() {
        var orders = jdbc.queryForList("SELECT DISTINCT order_id FROM order_saga_events ORDER BY order_id", UUID.class);
        for (UUID id : orders) {
            var saga = purchases.loadForUpdate(id);
            var state = saga.projection();
            jdbc.update("""
                    UPDATE orders SET track_id = ?, status = ?, payment_request_id = ?,
                        payment_id = ?, payment_event_id = ?, license_id = ?, owner_uid = COALESCE(?, owner_uid)
                    WHERE id = ?
                    """, state.trackId(), state.status().name(), state.paymentRequestId(),
                    state.paymentId(), state.paymentEventId(), state.licenseId(), saga.ownerUid(), id);
        }
        return orders.size();
    }
}
