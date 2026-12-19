package com.soundhub.license.infrastructure.adapter.out;

import com.soundhub.license.application.port.out.LicenseStore;
import com.soundhub.messaging.LicenseMessage;
import com.soundhub.messaging.Outbox;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcLicenseStore implements LicenseStore {

    private final JdbcTemplate jdbc;
    private final Outbox outbox;

    public JdbcLicenseStore(JdbcTemplate jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public void saveResult(LicenseMessage result) {
        int inserted = jdbc.update("""
                INSERT INTO license_issuances (order_id, track_id, payment_id, request_id, license_id, failure_reason)
                VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
                """, result.orderId(), result.trackId(), result.paymentId(), result.requestId(),
                result.licenseId(), result.failureReason());
        if (inserted == 1) {
            outbox.enqueue(result);
            return;
        }

        int duplicates = jdbc.queryForObject("""
                SELECT COUNT(*) FROM license_issuances
                WHERE order_id = ? AND track_id = ? AND payment_id = ? AND request_id = ?
                """, Integer.class, result.orderId(), result.trackId(), result.paymentId(), result.requestId());
        if (duplicates == 0) {
            throw new IllegalArgumentException("Conflicting license request identifiers");
        }
        outbox.replayResult(result.orderId(), result.requestId());
    }
}
