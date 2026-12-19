package com.soundhub.order.infrastructure.adapter.out;

import com.soundhub.messaging.CompensationHandler;
import com.soundhub.messaging.CompensationMessage;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcCompensationTarget implements CompensationHandler.Target {
    private final JdbcTemplate jdbc;

    public JdbcCompensationTarget(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean perform(CompensationMessage command) {
        return jdbc.update("""
                UPDATE orders SET released_at = CURRENT_TIMESTAMP
                WHERE id = ? AND track_id = ? AND released_at IS NULL
                AND payment_id = ? AND EXISTS (
                    SELECT 1 FROM prepared_compensations WHERE order_id = orders.id
                    AND command_id = ? AND dispatched_at IS NOT NULL
                    AND command_type = 'RELEASE_ORDER_RESERVATION')
                """, command.orderId(), command.trackId(), command.paymentId(), command.messageId()) == 1;
    }
}
