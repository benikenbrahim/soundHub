package com.soundhub.payment.infrastructure.adapter.out;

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
                UPDATE payments SET refunded_at = CURRENT_TIMESTAMP
                WHERE order_id = ? AND track_id = ? AND refunded_at IS NULL
                AND id = ? AND status = 'SUCCEEDED'
                """, command.orderId(), command.trackId(), command.paymentId()) == 1;
    }
}
