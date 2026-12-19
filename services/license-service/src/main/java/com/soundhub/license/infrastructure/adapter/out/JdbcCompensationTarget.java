package com.soundhub.license.infrastructure.adapter.out;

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
                UPDATE license_issuances SET revoked_at = CURRENT_TIMESTAMP
                WHERE order_id = ? AND track_id = ? AND revoked_at IS NULL
                AND payment_id = ? AND license_id = ?
                """, command.orderId(), command.trackId(), command.paymentId(), command.licenseId()) == 1;
    }
}
